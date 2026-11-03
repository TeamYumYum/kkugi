"""분류기·텍스트 순위 결합(S15P31E101-437 플랜 2.2·2.4).

규칙은 커밋된 `g2-rules.json`의 `w10` 슬롯에서만 읽고, 명령 인자로 받지 않는다(427 T35). 원점수는 섞지 않고 순위만 쓴다.
`classifier_top4_plus_text_slot`은 분류기 1~4위를 그대로 두고, 5위에 텍스트 순위에서 분류기 1~4위에 없는 가장 높은
후보를 넣는다. 그래서 결합 1위는 항상 분류기 1위다. 동률은 사전 index 순이다.

    python -m evaluation.text_fusion.fusion run --classifier <분류기 점수.json> --text <텍스트 점수.json>
        --out <새 결과.json> --ledger <원장> --run-id <실행 ID> [--dictionary <사전.json>] [--rules <규칙>]

분류기 점수 파일은 `{"model_sha256": .., "codes": [원코드 1,017개], "regions": [{"id": .., "scores": [..]}]}`이고
`codes`는 모델 클래스 순서다. 텍스트 점수 파일은 `{"model_id": .., "runtime_sha256": .., "dictionary_sha256": ..,
"regions": [{"id": .., "scores": [사전 전체 행 수만큼]}]}`이다. 모델 식별 값은 결과 `inputs`와 원장 행에 옮긴다.
두 파일의 영역 ID 목록과 순서가 같아야 한다.
"""

from __future__ import annotations

import argparse
import json
import math
import subprocess
import sys
from pathlib import Path

from evaluation.text_fusion import dictionary as dictionary_mod
from guard import rules as rules_mod
from guard.blocklist import write_outputs
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError, run_cli
from guard.ledger import Ledger, now
from guard.paths import reject_sealed
from guard.rules import sha256_bytes

JIRA = "S15P31E101-437"
STAGE = "S6-W10"
RULE = "classifier_top4_plus_text_slot"
W10_KEYS = frozenset({"rule", "keep_classifier_top", "output_top", "tie_break", "score_mixing", "dictionary", "adoption",
                      "dev_diagnosis_is_gate", "approval"})


def rule_of(rules: dict) -> dict:
    """`w10` 슬롯을 읽고 이 모듈이 아는 규칙인지 본다. 비었거나 다르면 코드 2."""
    w10 = rules_mod.require(rules, "w10")
    if not isinstance(w10, dict) or set(w10) != W10_KEYS:
        raise GuardError(INPUT_REJECTED, f"w10 슬롯의 키가 {sorted(W10_KEYS)}가 아니다")
    if (w10["rule"] != RULE or w10["keep_classifier_top"] != 4 or w10["output_top"] != 5
            or w10["tie_break"] != "dictionary_index" or w10["score_mixing"] is not False):
        raise GuardError(INPUT_REJECTED, f"w10 결합 규칙이 승인된 {RULE}(Top4 보존, 5위 텍스트 슬롯)이 아니다")
    d = w10["dictionary"]
    if not isinstance(d, dict) or not rules_mod._is_sha(d.get("sha256")) or d.get("version") != dictionary_mod.VERSION:
        raise GuardError(INPUT_REJECTED, "w10.dictionary에 사전 SHA256과 버전이 없다")
    return w10


def ranking(scores: list, order: list[int]) -> list[int]:
    """점수 내림차순 index 목록. 동률은 `order`(사전 index)가 작은 쪽이 앞이다. 유한한 실수만 받는다."""
    if not all(type(s) in (int, float) and math.isfinite(s) for s in scores):
        raise GuardError(INPUT_REJECTED, "점수에 유한한 실수가 아닌 값이 있다")
    return sorted(range(len(scores)), key=lambda i: (-scores[i], order[i]))


def fuse(classifier_ids: list[str], text_ids: list[str], keep: int = 4, top: int = 5) -> tuple[list[str], str | None]:
    """분류기 순위 앞 `keep`개 뒤에, 텍스트 순위에서 그 안에 없는 첫 후보를 붙인다. 텍스트 슬롯 후보를 함께 돌려준다."""
    if top != keep + 1:
        raise GuardError(INPUT_REJECTED, "텍스트 슬롯은 하나다")
    head = classifier_ids[:keep]
    slot = next((c for c in text_ids if c not in head), None)
    if slot is None:
        return classifier_ids[:top], None
    return head + [slot], slot


def fuse_regions(classifier: dict, text: dict, dictionary: dict, w10: dict) -> list[dict]:
    """영역마다 분류기 Top5와 결합 Top5를 낸다. 입력은 전체 사전 점수이며 후보를 줄이지 않는다(A12)."""
    entries = dictionary["entries"]
    index = {e["id"]: e["index"] for e in entries}
    base = [e["id"] for e in entries[:dictionary_mod.BASE_ROWS]]
    codes = classifier.get("codes")
    if not isinstance(codes, list) or len(codes) != len(set(codes)) or set(codes) != set(base):
        raise GuardError(INPUT_REJECTED, "분류기 codes가 사전의 1,017 원코드 전체와 다르다")
    c_regions, t_regions = classifier.get("regions"), text.get("regions")
    if not isinstance(c_regions, list) or not isinstance(t_regions, list) or not c_regions:
        raise GuardError(INPUT_REJECTED, "regions가 비었거나 목록이 아니다")
    if [r.get("id") for r in c_regions] != [r.get("id") for r in t_regions]:
        raise GuardError(INPUT_REJECTED, "분류기와 텍스트의 영역 ID 목록이 다르다")
    if len({r["id"] for r in c_regions}) != len(c_regions):
        raise GuardError(INPUT_REJECTED, "영역 ID가 중복된다")
    c_order = [index[c] for c in codes]
    t_order = list(range(len(entries)))
    keep, top = w10["keep_classifier_top"], w10["output_top"]
    out = []
    for cr, tr in zip(c_regions, t_regions):
        cs, ts = cr.get("scores"), tr.get("scores")
        if not isinstance(cs, list) or len(cs) != len(codes):
            raise GuardError(INPUT_REJECTED, f"영역 {cr['id']}의 분류기 점수 수가 {len(codes)}가 아니다")
        if not isinstance(ts, list) or len(ts) != len(entries):
            raise GuardError(INPUT_REJECTED, f"영역 {cr['id']}의 텍스트 점수 수가 사전 {len(entries)}행과 다르다")
        c_ids = [codes[i] for i in ranking(cs, c_order)]
        t_ids = [entries[i]["id"] for i in ranking(ts, t_order)]
        fused, slot = fuse(c_ids, t_ids, keep, top)
        out.append({"id": cr["id"], "classifier_top5": c_ids[:top], "text_top5": t_ids[:top], "fused_top5": fused,
                    "text_slot": slot})
    return out


def model_identity(classifier: dict, text: dict) -> dict:
    """점수 파일의 모델 식별 값을 확인해 돌려준다. 없거나 형식이 틀리면 코드 2(리뷰 F4)."""
    if not rules_mod._is_sha(classifier.get("model_sha256")):
        raise GuardError(INPUT_REJECTED, "분류기 점수 파일에 model_sha256(64자리 소문자 hex)이 없다")
    model_id = text.get("model_id")
    if not isinstance(model_id, str) or not model_id.strip():
        raise GuardError(INPUT_REJECTED, "텍스트 점수 파일에 model_id가 없다")
    if not rules_mod._is_sha(text.get("runtime_sha256")):
        raise GuardError(INPUT_REJECTED, "텍스트 점수 파일에 runtime_sha256(64자리 소문자 hex)이 없다")
    return {"classifier_model_sha256": classifier["model_sha256"], "text_model_id": model_id,
            "text_runtime_sha256": text["runtime_sha256"]}


def _read(path) -> dict:
    try:
        doc = json.loads(Path(path).read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        raise GuardError(INPUT_REJECTED, f"입력을 읽지 못했다: {path}: {e}") from e
    if not isinstance(doc, dict):
        raise GuardError(INPUT_REJECTED, f"입력 최상위가 객체가 아니다: {path}")
    return doc


def _code_state() -> tuple[str | None, bool | None]:
    here = Path(__file__).resolve().parent
    try:
        head = subprocess.run(["git", "-C", str(here), "rev-parse", "HEAD"], check=True, capture_output=True).stdout
        dirty = subprocess.run(["git", "-C", str(here), "status", "--porcelain", "--", "."], check=True,
                               capture_output=True).stdout
    except (subprocess.CalledProcessError, OSError):
        return None, None
    return head.decode().strip(), bool(dirty.strip())


def run(args: argparse.Namespace) -> dict:
    """규칙 SHA·사전 SHA를 대조한 뒤 결합 결과와 원장 행을 함께 쓴다. 거부하면 출력이 없다."""
    reject_sealed(args.classifier, args.text, args.dictionary, args.out, args.ledger, args.rules)
    if Path(args.out).exists():
        raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {args.out}")
    ledger = Ledger(args.ledger)
    started = now()
    info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
    w10 = rule_of(info["rules"])
    dictionary_sha = dictionary_mod.sha256_file(args.dictionary)
    if dictionary_sha != w10["dictionary"]["sha256"]:
        raise GuardError(INPUT_PIN_MISMATCH, f"사전 SHA {dictionary_sha}가 w10의 {w10['dictionary']['sha256']}와 다르다")
    dictionary = dictionary_mod.load(args.dictionary)
    classifier, text = _read(args.classifier), _read(args.text)
    if text.get("dictionary_sha256") != dictionary_sha:
        raise GuardError(INPUT_PIN_MISMATCH, "텍스트 점수 파일이 다른 사전으로 계산됐다")
    inputs = {"classifier": dictionary_mod.sha256_file(args.classifier), "text": dictionary_mod.sha256_file(args.text),
              "dictionary": dictionary_sha, **model_identity(classifier, text)}
    regions = fuse_regions(classifier, text, dictionary, w10)
    commit, dirty = _code_state()
    doc = {"jira": JIRA, "stage": STAGE, "rule": w10["rule"], "rules_sha256": info["rules_sha"],
           "rules_commit": info["rules_commit"], "dictionary_sha256": dictionary_sha, "code_commit": commit,
           "code_dirty": dirty, "inputs": inputs, "regions": regions}
    data = (json.dumps(doc, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")
    row = {"run_id": args.run_id, "jira": JIRA, "stage": STAGE, "started_at": started, "ended_at": now(),
           "rules_sha": info["rules_sha"], "rules_commit": info["rules_commit"], "code_commit": commit, "inputs": inputs,
           "output_path": str(args.out), "output_sha": sha256_bytes(data), "exit_code": 0,
           "note": "도구 폴더에 커밋되지 않은 변경 있음" if dirty else None}
    write_outputs([(Path(args.out), data)], ledger, {k: v for k, v in row.items() if v is not None})
    return doc


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0], allow_abbrev=False)
    sub = parser.add_subparsers(dest="cmd", required=True)
    r = sub.add_parser("run", allow_abbrev=False)
    r.add_argument("--classifier", required=True)
    r.add_argument("--text", required=True)
    r.add_argument("--out", required=True)
    r.add_argument("--ledger", required=True)
    r.add_argument("--run-id", required=True)
    r.add_argument("--dictionary", default=str(dictionary_mod.DEFAULT_DICTIONARY))
    r.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    run(parser.parse_args(argv))


if __name__ == "__main__":
    sys.exit(run_cli(main))
