"""분류기 코드 → W03 정준 ID 매핑(S15P31E101-745). G3 동결 기록의 `mapping` 슬롯이 가리키는 파일을 만든다.

W03 결정표(`canonical_id_decisions.csv`)의 행은 승인된 정준 ID를 그대로 옮긴다. 결정표 밖의 신규 클래스는 원코드를
그대로 정준 ID로 쓰는 1:1 제안으로 두고 `proposed`에 모은다. 제안이 남아 있으면 `status`는 `draft`다.
신규 클래스 승인은 별도 승인 기록(`--approval`)으로 받는다. 결정표는 정준 ID 버전과 SHA가 고정된 승인 원본이고,
sim 표가 같은 정준 ID 버전을 요구하므로 고치지 않는다. 사진·예측·D6는 읽지 않는다.

    python -m evaluation.d6_eval.mapping build --classes <classes.json> --w03 <결정표.csv> [--approval <승인.json>] --out <매핑.json>
    python -m evaluation.d6_eval.mapping check --mapping <매핑.json> --classes <classes.json> --w03 <결정표.csv> [--approval <승인.json>]
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import re
import sys
from pathlib import Path

SCHEMA = "w11-canonical-mapping/1"
APPROVED = "USER_APPROVED_1_TO_1"
APPROVAL_SCHEMA = "w11-new-class-approval/1"
AI_ACTOR = re.compile(r"claude|codex|gpt|assistant|^local_", re.IGNORECASE)


def _sha(path: Path) -> str:
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def _approved_codes(path: str | Path | None) -> set[str]:
    if path is None:
        return set()
    doc = json.loads(Path(path).read_text(encoding="utf-8"))
    if doc.get("schema") != APPROVAL_SCHEMA or doc.get("rule") != "source_code_1to1":
        raise ValueError("승인 기록의 schema나 rule이 다르다")
    approver = doc.get("approved_by")
    if not isinstance(approver, str) or not approver.strip() or AI_ACTOR.search(approver):
        raise ValueError(f"승인자가 사람 이름이 아니다: {approver!r}")
    if not doc.get("approved_at") or not doc.get("quote"):
        raise ValueError("승인 시각이나 원문이 없다")
    codes = doc.get("codes")
    if not isinstance(codes, list) or not codes or len(set(codes)) != len(codes):
        raise ValueError("승인 코드 목록이 비었거나 중복이 있다")
    return set(codes)


def build(classes_path: str | Path, w03_path: str | Path, approval_path: str | Path | None = None) -> dict:
    classes = json.loads(Path(classes_path).read_text(encoding="utf-8"))
    with open(w03_path, encoding="utf-8-sig", newline="") as f:
        w03 = list(csv.DictReader(f))
    if [c.get("index") for c in classes] != list(range(len(classes))):
        raise ValueError("classes.json의 index가 0부터 연속이 아니다")
    if len(classes) < len(w03):
        raise ValueError(f"classes.json {len(classes)}개가 W03 결정표 {len(w03)}행보다 적다")
    versions = {r["canonical_id_version"] for r in w03}
    if len(versions) != 1:
        raise ValueError(f"W03 정준 ID 버전이 하나가 아니다: {sorted(versions)}")

    approved = _approved_codes(approval_path)
    rows, proposed = [], []
    for c in classes:
        i = c["index"]
        if i < len(w03):
            r = w03[i]
            if int(r["union_index"]) != i or r["source_code"] != c["code"]:
                raise ValueError(f"index {i}: classes 코드 {c['code']}가 W03 {r['union_index']}·{r['source_code']}와 다르다")
            if r["approval_status"] != APPROVED:
                raise ValueError(f"index {i}: W03 승인 상태가 {r['approval_status']}다")
            canonical, basis = r["evaluation_canonical_id"], "w03_approved"
        else:
            canonical = c["code"]
            if c["code"] in approved:
                basis = "approved_1to1"
                approved.discard(c["code"])
            else:
                basis = "proposed_1to1"
                proposed.append(c["code"])
        rows.append({"index": i, "code": c["code"], "name": c["name"], "canonical_id": canonical, "basis": basis})

    if approved:
        raise ValueError(f"승인 기록의 코드가 W03 밖 신규 클래스가 아니다: {sorted(approved)}")

    seen: dict[str, int] = {}
    for row in rows:
        if row["canonical_id"] in seen:
            raise ValueError(f"정준 ID {row['canonical_id']}가 index {seen[row['canonical_id']]}와 {row['index']}에 겹친다")
        seen[row["canonical_id"]] = row["index"]

    doc = {"schema": SCHEMA, "status": "draft" if proposed else "approved", "canonical_id_version": versions.pop(),
           "classes_sha256": _sha(classes_path), "w03_decisions_sha256": _sha(w03_path)}
    if approval_path is not None:
        doc["new_class_approval_sha256"] = _sha(approval_path)
    return {**doc, "proposed": proposed, "rows": rows}


def dumps(doc: dict) -> bytes:
    return (json.dumps(doc, ensure_ascii=False, indent=1) + "\n").encode("utf-8")


def check(mapping_path: str | Path, classes_path: str | Path, w03_path: str | Path,
          approval_path: str | Path | None = None) -> dict:
    """저장한 매핑이 입력에서 다시 만든 매핑과 bytes까지 같은지 본다."""
    doc = build(classes_path, w03_path, approval_path)
    if Path(mapping_path).read_bytes() != dumps(doc):
        raise ValueError("매핑 파일이 classes.json·W03 결정표에서 다시 만든 결과와 다르다")
    return doc


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="W11 분류기 코드 → W03 정준 ID 매핑")
    sub = parser.add_subparsers(dest="cmd", required=True)
    for name in ("build", "check"):
        p = sub.add_parser(name)
        p.add_argument("--classes", required=True)
        p.add_argument("--w03", required=True)
        p.add_argument("--approval")
        if name == "build":
            p.add_argument("--out", required=True)
        else:
            p.add_argument("--mapping", required=True)
    args = parser.parse_args(argv)
    if args.cmd == "build":
        doc = build(args.classes, args.w03, args.approval)
        Path(args.out).write_bytes(dumps(doc))
    else:
        doc = check(args.mapping, args.classes, args.w03, args.approval)
    print(json.dumps({"status": doc["status"], "rows": len(doc["rows"]), "proposed": doc["proposed"]}, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except ValueError as e:
        print(f"오류: {e}", file=sys.stderr)
        sys.exit(2)
