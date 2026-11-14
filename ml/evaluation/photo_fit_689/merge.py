"""나눠 실행한 사진 입력 맞춤 비교(S15P31E101-695) 결과를 하나로 합친다.

    cd ml && python -m evaluation.photo_fit_689.merge --part a.json --part b.json \
        --expect-c-gt 11994,13502 --out merged.json

지표가 모두 맞힌 수라서 구간별 값을 더하면 한 번에 실행한 값이 된다. 부분 결과의 입력 핀·배치 크기·코드 커밋·규칙 SHA가 같고
구간이 0에서 `val_rows_total`까지 빈틈·겹침 없이 이어질 때만 더하고, 아니면 거부한다. 서버 데이터를 열지 않는다.
채택 기준은 플랜 `plans/S15P31E101-689.md` 2장 B와 같다: P·S 각각 전체 사진과 정답 크롭의 Top1·Top3이 모두 C 이상이면 통과,
둘 다 통과하면 전체 사진 Top1이 높은 쪽(같으면 P)이다.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from guard.exit_codes import INPUT_REJECTED, GuardError
from guard.rules import sha256_file
from training.w09a import common

JIRA = "S15P31E101-695"

SHARED = ("inputs", "batch_size", "code_commit", "rules_sha256", "val_rows_total")
PASS_KEYS = (("whole", "top1"), ("whole", "top3"), ("gt", "top1"), ("gt", "top3"))


def _rows(part: dict) -> int:
    return part["metrics"]["whole"]["C"]["n"]


def _check_parts(parts: list[dict]) -> list[dict]:
    if not parts:
        raise GuardError(INPUT_REJECTED, "합칠 부분 결과가 없다")
    for key in SHARED:
        if any(p.get(key) != parts[0].get(key) for p in parts):
            raise GuardError(INPUT_REJECTED, f"부분 결과의 {key}가 서로 다르다")
    if any(p.get("stopped") is not None for p in parts):
        raise GuardError(INPUT_REJECTED, "중단된 부분 결과는 합칠 수 없다")
    if any(p.get("code_dirty") is not False for p in parts):
        raise GuardError(INPUT_REJECTED, "커밋되지 않은 코드로 잰 부분 결과는 합칠 수 없다(code_dirty)")
    ordered = sorted(parts, key=lambda p: p["offset"])
    expected = 0
    for p in ordered:
        if p["offset"] != expected:
            raise GuardError(INPUT_REJECTED, f"구간이 이어지지 않는다: offset {p['offset']}, 기대 {expected}")
        expected += _rows(p)
    if expected != parts[0]["val_rows_total"]:
        raise GuardError(INPUT_REJECTED, f"구간 끝 {expected}이 val_rows_total {parts[0]['val_rows_total']}과 다르다")
    return ordered


def _sum_metrics(parts: list[dict]) -> dict:
    return {cond: {mode: {k: sum(p["metrics"][cond][mode][k] for p in parts) for k in counts}
                   for mode, counts in modes.items()}
            for cond, modes in parts[0]["metrics"].items()}


def _adopt(metrics: dict) -> str:
    passed = [m for m in ("P", "S") if all(metrics[c][m][k] >= metrics[c]["C"][k] for c, k in PASS_KEYS)]
    if not passed:
        return "none"
    return max(passed, key=lambda m: (metrics["whole"][m]["top1"], m == "P"))


def merge(parts: list[dict], expect_c_gt: tuple[int, int] | None) -> dict:
    """부분 결과 문서들을 합친 지표와 재현 여부, 채택 판정을 돌려준다. 파일 이름·SHA는 CLI가 `parts`에 덧붙인다."""
    ordered = _check_parts(parts)
    metrics = _sum_metrics(ordered)
    reproduced = None
    if expect_c_gt is not None:
        reproduced = (metrics["gt"]["C"]["top1"], metrics["gt"]["C"]["top5"]) == tuple(expect_c_gt)
    first = ordered[0]
    return {"jira": JIRA,
            "parts": [{"offset": p["offset"], "n": _rows(p), "seconds": p.get("seconds")} for p in ordered],
            **{k: first[k] for k in SHARED}, "metrics": metrics,
            "expect_c_gt": list(expect_c_gt) if expect_c_gt is not None else None, "reproduced": reproduced,
            "adopt": _adopt(metrics) if reproduced else None}


def main(argv: list[str] | None = None) -> dict:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--part", action="append", default=[], required=True, help="부분 결과 JSON. 구간마다 한 번씩")
    p.add_argument("--expect-c-gt", help="C 정답 크롭 Top1,Top5 기대값(627 결과 11994,13502)")
    p.add_argument("--out", required=True)
    args = p.parse_args(argv)
    out = Path(args.out)
    if out.exists():
        raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {out}")
    expect = tuple(int(v) for v in args.expect_c_gt.split(",")) if args.expect_c_gt else None
    paths = [Path(x) for x in args.part]
    docs = [json.loads(x.read_text(encoding="utf-8")) for x in paths]
    doc = merge(docs, expect)
    by_offset = {d["offset"]: x for d, x in zip(docs, paths)}
    for entry in doc["parts"]:
        path = by_offset[entry["offset"]]
        entry |= {"file": path.name, "sha256": sha256_file(path)}
    out.write_bytes(common.canonical(doc))
    print(json.dumps({"reproduced": doc["reproduced"], "adopt": doc["adopt"], "val_rows_total": doc["val_rows_total"]},
                     ensure_ascii=False))
    return doc


if __name__ == "__main__":
    sys.exit(common.cli(main))
