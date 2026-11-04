"""분할 v2 동결 manifest → 학습용 데이터셋 폴더(S15P31E101-434 플랜 2.2, 436 Q-436-10 A).

    python -m training.w09a.split_v2_labels --freeze ../ml/datasets/splits/aihub-union-split-v2.freeze.json \\
        --freeze-sha <동결 기록 SHA> --manifest <동결 manifest> --union-dir <union 빌드 폴더> --out-dir <새 폴더> \\
        --ledger <원장> --run-id <실행 ID>

출력 폴더에는 `labels.csv`(union 열 + `bundle_id`, `split`은 v2 값), `classes.json`(union 사본), `stats.json`(union 값 +
분할 v2 정보), 결과 `split_v2_labels.json`을 쓴다. **test 묶음(진단·게이트·71564 나머지)과 manifest에 없는 행은 쓰지 않는다.**
그래서 학습 도구는 평가 사진의 경로를 받지 못한다. 사진은 union 폴더에 그대로 두고 학습 설정 `image_root`로 가리킨다.

입력은 SHA 사슬로 대조한다. 동결 기록은 `--freeze-sha`, manifest는 기록의 `manifest_sha256`, union `labels.csv`는 기록의
`inputs.labels_csv`와 같아야 한다. 다르면 코드 4다.
"""

from __future__ import annotations

import argparse
import csv
import io
import json
import sys
from collections import Counter
from pathlib import Path

from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError

from . import common

KEPT_SPLITS = ("train", "val")
ALL_SPLITS = ("train", "val", "test")
RESULT_NAME = "split_v2_labels.json"


def build(freeze_path: Path, freeze_sha: str, manifest_path: Path, union_dir: Path) -> tuple[dict, list[tuple[str, bytes]]]:
    """(결과 문서, [(파일 이름, bytes)])를 돌려준다. 출력 bytes는 입력 행 순서와 무관하게 같다."""
    common.pin(freeze_path, freeze_sha, "동결 기록")
    record = json.loads(freeze_path.read_text(encoding="utf-8"))
    common.pin(manifest_path, record["manifest_sha256"], "manifest")
    labels_path = union_dir / "labels.csv"
    common.pin(labels_path, record["inputs"]["labels_csv"], "union labels.csv")

    wanted: dict[tuple[str, str], tuple[str, str, str, str]] = {}  # (source, stem) → (split, bundle_id, work_path, code)
    skipped = Counter()
    for b in json.loads(manifest_path.read_text(encoding="utf-8"))["bundles"]:
        split = b.get("split")
        if split not in ALL_SPLITS:
            raise GuardError(INPUT_REJECTED, f"manifest 묶음의 분할을 모른다: {b.get('bundle_id')} {split!r}")
        if split not in KEPT_SPLITS:
            skipped[split] += len(b["members"])
            continue
        for m in b["members"]:
            wanted[(m["source"], m["stem"])] = (split, b["bundle_id"], m["work_path"], m["code"])

    with open(labels_path, encoding="utf-8", newline="") as f:
        reader = csv.DictReader(f)
        fields = list(reader.fieldnames or [])
        rows = []
        for lab in reader:
            hit = wanted.get((lab["source"], lab["stem"]))
            if hit is None:
                continue
            split, bundle_id, work_path, code = hit
            if lab["work_path"] != work_path or lab["code"] != code:
                raise GuardError(INPUT_PIN_MISMATCH, f"union labels.csv 행이 manifest와 다르다: {lab['source']} {lab['stem']}")
            rows.append({**lab, "split": split, "bundle_id": bundle_id})
    if len(rows) != len(wanted):
        found = {(r["source"], r["stem"]) for r in rows}
        missing = sorted(k for k in wanted if k not in found)
        raise GuardError(INPUT_REJECTED, f"union labels.csv에 없는 manifest 멤버 {len(missing)}개: {missing[:3]}")
    rows.sort(key=lambda r: (r["source"], r["stem"]))

    buf = io.StringIO()
    w = csv.DictWriter(buf, fieldnames=fields + (["bundle_id"] if "bundle_id" not in fields else []), lineterminator="\n")
    w.writeheader()
    w.writerows(rows)
    labels_bytes = buf.getvalue().encode("utf-8")

    counts = {s: dict(sorted(Counter(r["source"] for r in rows if r["split"] == s).items())) for s in KEPT_SPLITS}
    stats = json.loads((union_dir / "stats.json").read_text(encoding="utf-8"))
    stats.update({"dataset_version": f"{record['split_version']}+{stats.get('dataset_version')}",
                  "split_version": record["split_version"], "freeze_record_sha256": freeze_sha,
                  "split_v2_counts": counts, "split_v2_excluded_test_images": sum(skipped.values())})
    files = [("labels.csv", labels_bytes),
             ("classes.json", (union_dir / "classes.json").read_bytes()),
             ("stats.json", common.canonical(stats))]
    doc = {"inputs": {"freeze_record": freeze_sha, "manifest": record["manifest_sha256"],
                      "labels_csv": record["inputs"]["labels_csv"], "split_version": record["split_version"]},
           "counts": counts, "excluded_test_images": dict(sorted(skipped.items())), "rows": len(rows),
           "union_dir": union_dir.as_posix()}
    return doc, files


def main(argv: list[str] | None = None) -> dict:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--freeze", required=True)
    parser.add_argument("--freeze-sha", required=True, help="동결 기록의 기대 SHA256(커밋된 파일)")
    parser.add_argument("--manifest", required=True)
    parser.add_argument("--union-dir", required=True)
    parser.add_argument("--out-dir", required=True, help="새 폴더")
    common.add_common_args(parser)
    args = parser.parse_args(argv)
    out_dir = Path(args.out_dir)
    names = (RESULT_NAME, "labels.csv", "classes.json", "stats.json")

    def compute(rules: dict):
        doc, files = build(Path(args.freeze), args.freeze_sha, Path(args.manifest), Path(args.union_dir))
        return doc, [(out_dir / name, data) for name, data in files]

    doc = common.run(args, "W09a-split-labels", [out_dir / n for n in names],
                     [args.freeze, args.manifest, args.union_dir], compute)
    print({"rows": doc["rows"], "counts": doc["counts"], "excluded_test_images": doc["excluded_test_images"]})
    return doc


if __name__ == "__main__":
    sys.exit(common.cli(main))
