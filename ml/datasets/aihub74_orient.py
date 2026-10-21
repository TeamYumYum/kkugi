"""v2 원본과 XML에서 EXIF 방향을 교정한 새 데이터셋을 만든다. 기존 출력은 덮어쓰지 않는다."""
from __future__ import annotations

import argparse
import csv
import hashlib
import json
import logging
import os
import shutil
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

from PIL import Image, ImageOps

from aihub74_build import Box, BuildError, LABEL_FIELDS, clean_box, load_labels

log = logging.getLogger(__name__)


def orient_one(item):
    row, label, base, out = item
    row = dict(row)
    src = base / row["raw_path"]
    dst = out / "work1024" / row["code"] / (row["stem"] + ".jpg")
    counts = Counter()
    with Image.open(src) as raw:
        raw_size = raw.size
        orientation = raw.getexif().get(274, 1)
        im = ImageOps.exif_transpose(raw).convert("RGB")
    w, h = im.size
    if label.width and label.height:
        if (label.width, label.height) != (w, h):
            raise BuildError(f"XML 크기가 정방향 이미지와 다르다: {row['stem']} XML={(label.width, label.height)} image={(w, h)}")
    else:
        counts["inferred_xml_size"] += 1
    counts[f"exif_{orientation}"] += 1
    im.thumbnail((1024, 1024), Image.Resampling.LANCZOS)
    ww, wh = im.size
    dst.parent.mkdir(parents=True, exist_ok=True)
    tmp = dst.with_suffix(".part")
    im.save(tmp, format="JPEG", quality=90)
    os.replace(tmp, dst)
    row.update(raw_w=raw_size[0], raw_h=raw_size[1], work_w=ww, work_h=wh,
               raw_path=os.path.relpath(src, out), work_path=os.path.relpath(dst, out))
    # XML is in the upright canvas. Use each axis separately to account for thumbnail rounding.
    for kind in ("dish", "food"):
        box = getattr(label, kind)
        if box is not None:
            if box.xmin < 0 or box.ymin < 0 or box.xmax > w or box.ymax > h:
                counts[f"clipped_{kind}"] += 1
            values = [round(box.xmin * ww / w), round(box.ymin * wh / h),
                      round(box.xmax * ww / w), round(box.ymax * wh / h)]
            box = clean_box(Box(*[max(0, min(v, bound)) for v, bound in zip(values, (ww, wh, ww, wh))]))
            if box is None:
                counts[f"degenerate_{kind}"] += 1
        for key in ("xmin", "ymin", "xmax", "ymax"):
            row[f"{kind}_{key}"] = getattr(box, key) if box is not None else ""
    row["multi_food"] = int(label.multi_food)
    return row, counts


def _file_hash(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def build(base: Path, label_zip: Path, out: Path, workers: int = 4) -> dict:
    base, out = base.resolve(), out.resolve()
    if out.exists():
        raise BuildError(f"출력 경로가 이미 있다. 기존 데이터 보호를 위해 중단한다: {out}")
    if base == out or base in out.parents:
        raise BuildError("출력은 base 밖의 새 디렉터리여야 한다")
    labels, _ = load_labels(label_zip)
    with (base / "labels.csv").open(encoding="utf-8", newline="") as f:
        rows = list(csv.DictReader(f))
    splits = json.loads((base / "split.json").read_text(encoding="utf-8"))
    for row in rows:
        if row["stem"] not in labels:
            raise BuildError(f"XML 누락: {row['stem']}")
        if splits.get(row["set_id"]) != row["split"]:
            raise BuildError(f"분할 불일치: {row['stem']}")
    out.mkdir(parents=True)
    # A failed build has no stats.json and cannot be mistaken for a completed dataset.
    (out / "BUILDING").write_text("EXIF upright XML canvas; incomplete until stats.json exists", encoding="utf-8")
    counts = Counter()
    items = ((r, labels[r["stem"]], base, out) for r in rows)
    with ProcessPoolExecutor(max_workers=workers) as pool, (out / "labels.csv").open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=LABEL_FIELDS)
        writer.writeheader()
        for i, (row, changes) in enumerate(pool.map(orient_one, items, chunksize=32), 1):
            writer.writerow(row)
            counts.update(changes)
            if i % 1000 == 0:
                log.info("교정 %d/%d", i, len(rows))
    for name in ("classes.json", "split.json"):
        shutil.copyfile(base / name, out / name)
    stats = {"dataset_version": out.name, "base_version": base.name, "images": len(rows),
             "classes": len(json.loads((base / "classes.json").read_text(encoding="utf-8"))),
             "split_counts": dict(Counter(r["split"] for r in rows)),
             "preprocessing": {"exif_transpose": True, "annotation_canvas": "upright",
                               "missing_xml_size_policy": "infer upright canvas from original image",
                               "work_long_side": 1024, "jpeg_quality": 90},
             "corrections": dict(counts),
             "source_labels_sha256": hashlib.sha256((base / "labels.csv").read_bytes()).hexdigest(),
             "source_xml_sha256": _file_hash(label_zip)}
    (out / "stats.json").write_text(json.dumps(stats, ensure_ascii=False, indent=2), encoding="utf-8")
    (out / "BUILDING").unlink()
    return stats


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--base", type=Path, required=True)
    p.add_argument("--labels", type=Path, required=True)
    p.add_argument("--out", type=Path, required=True, help="새 데이터셋 디렉터리 전체 경로")
    p.add_argument("--workers", type=int, default=4)
    a = p.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    log.info("완료: %s", build(a.base, a.labels, a.out, a.workers))


if __name__ == "__main__":
    main()
