"""D6 지문 추출: 사람 승인 한 번으로 실행한다(S15P31E101-428 플랜 2.6, 결정 Q-428-4).

이 도구만 봉인 파일을 읽는다. 읽는 것은 인자로 받은 두 seal JSON뿐이다. 사진(`images/`), `collection.json`,
`.crosscheck.json`은 열지 않는다. 먼저 두 파일의 SHA를 규칙 파일 `d6.seal_files`와 대조하고, 다르면 코드 4로 멈춘다.
출력은 manifest 항목의 `sha256`·`upright_rgb_sha256`·`dhash`만 담는다. 지문 기준으로 정렬하고 중복을 없앤다.
출력 경로가 이미 있거나 봉인 경로 안이면 코드 2로 거부한다. 두 번째 추출은 새 승인과 새 버전 파일로 한다.

    python -m guard.extract_d6 --seal <a.seal.json> --seal <b.seal.json> \
        --out plans/S15P31E101-428/d6_fingerprints_v1.json --approval-ref "<승인 원문 위치>" --ledger <원장>
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from guard import rules as rules_mod
from guard.blocklist import write_outputs
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError, run_cli
from guard.ledger import Ledger
from guard.paths import reject_sealed
from guard.rules import sha256_bytes

FIELDS = ("sha256", "upright_rgb_sha256", "dhash")
SEAL_SUFFIX = ".seal.json"


def extract(seal_paths: list[str | Path], out_path: str | Path, rules: dict, ledger: Ledger, approval_ref: str,
            run_id: str = "d6-extract", rules_sha: str | None = None, command: str | None = None) -> dict:
    if not approval_ref or not approval_ref.strip():
        raise GuardError(INPUT_REJECTED, "사람 승인 원문 위치(--approval-ref)가 없다")
    reject_sealed(out_path)
    if Path(out_path).exists():
        raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {out_path}")
    expected = {f["sha256"]: f["name"] for f in rules_mod.require(rules, "d6", "seal_files")}
    if len(seal_paths) != len(expected):
        raise GuardError(INPUT_REJECTED, f"seal 파일은 정확히 {len(expected)}개다")
    blobs = []
    for p in seal_paths:
        p = Path(p)
        if not p.name.endswith(SEAL_SUFFIX) or not p.is_file():
            raise GuardError(INPUT_REJECTED, f"seal JSON 파일만 읽는다: {p}")
        data = p.read_bytes()
        blobs.append((sha256_bytes(data), data))
    actual = sorted(s for s, _ in blobs)
    if actual != sorted(expected) or len(set(actual)) != len(actual):
        raise GuardError(INPUT_PIN_MISMATCH, f"seal 파일 SHA {actual}가 규칙 값 {sorted(expected)}와 다르다")

    entries = set()
    for _, data in blobs:
        try:
            manifest = json.loads(data.decode("utf-8"))["manifest"]
        except (ValueError, KeyError, TypeError) as e:
            raise GuardError(INPUT_REJECTED, f"seal 파일에 manifest가 없다: {e}") from e
        for item in manifest:
            entry = tuple(item.get(k) for k in FIELDS)
            if not (_hex(entry[0], 64) and _hex(entry[1], 64) and _hex(entry[2], 16)):
                raise GuardError(INPUT_REJECTED, "seal manifest 항목의 지문 형식이 맞지 않는다")
            entries.add(entry)
    doc = {
        "version": "d6-fingerprints-v1",
        "source_seal_sha256": actual,
        "count": len(entries),
        "fingerprints": [dict(zip(FIELDS, e)) for e in sorted(entries)],
    }
    out = (json.dumps(doc, ensure_ascii=False, indent=1) + "\n").encode("utf-8")
    out_sha = sha256_bytes(out)
    # 원장 사슬을 먼저 검사하고, 원장 추가가 실패하면 출력을 남기지 않는다(U9).
    write_outputs([(Path(out_path), out)], ledger,
                  {"run_id": run_id, "stage": "d6_extract", "command": command, "rules_sha": rules_sha,
                   "inputs": {"seal_sha256": actual}, "output_path": str(out_path), "output_sha": out_sha,
                   "approval_ref": approval_ref, "d6_photos_opened": 0, "exit_code": 0})
    return {"output_sha256": out_sha, "count": len(entries)}


def _hex(value, n: int) -> bool:
    return isinstance(value, str) and len(value) == n and all(c in "0123456789abcdef" for c in value)


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="D6 지문 추출(사람 승인 한 번)")
    parser.add_argument("--seal", action="append", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--approval-ref", required=True)
    parser.add_argument("--ledger", required=True)
    parser.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    parser.add_argument("--run-id", default="d6-extract")
    args = parser.parse_args(argv)
    ledger = Ledger(args.ledger)
    reject_sealed(args.ledger)
    info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
    result = extract(args.seal, args.out, info["rules"], ledger, args.approval_ref, args.run_id, info["rules_sha"],
                     " ".join(sys.argv))
    print(json.dumps(result))


if __name__ == "__main__":
    sys.exit(run_cli(main))
