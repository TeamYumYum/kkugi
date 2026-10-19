"""aihub74_derive 테스트. 실제 데이터 없이 합성 base 데이터셋으로 돈다(plans/S15P31E101-92.md 3장)."""

from __future__ import annotations

import csv
import json
from pathlib import Path

import pytest

import aihub74_build as b
import aihub74_derive as d

CODES = ["01011001", "06013003", "07014002"]  # 쌀밥, 두부구이, 두부부침


def _classes() -> dict:
    return {c: {"name": n, "serving_g": g, "nutrition": {"kcal": k}}
            for c, n, g, k in zip(CODES, ["쌀밥", "두부구이", "두부부침"], [210.0, 100.0, 100.0], [334.8, 91.0, 135.0])}


def _row(stem: str, code: str, split: str, food=(10, 10, 500, 400), dish=(0, 0, 600, 450)) -> dict:
    r = {"stem": stem, "set_id": b.set_id_of(stem), "code": code, "split": split,
         "raw_path": f"raw/{code}/{stem}.jpg", "work_path": f"work1024/{code}/{stem}.jpg",
         "raw_w": 2000, "raw_h": 1500, "work_w": 1024, "work_h": 768, "multi_food": 0}
    for prefix, box in (("food", food), ("dish", dish)):
        for k, v in zip(("xmin", "ymin", "xmax", "ymax"), box or ("", "", "", "")):
            r[f"{prefix}_{k}"] = v
    return r


def _make_base(root: Path, rows: list[dict]) -> Path:
    base = root / "aihub74-val-v1"
    base.mkdir(parents=True)
    with open(base / "labels.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=b.LABEL_FIELDS)
        w.writeheader()
        w.writerows(rows)
    (base / "split.json").write_text(json.dumps({r["set_id"]: r["split"] for r in rows}), encoding="utf-8")
    (base / "classes.json").write_text(json.dumps(_classes(), ensure_ascii=False), encoding="utf-8")
    (base / "stats.json").write_text(json.dumps({"dataset_version": "aihub74-val-v1"}), encoding="utf-8")
    for r in rows:
        p = base / r["work_path"]
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(r["stem"].encode())
    return base


def _merges(tmp: Path, text: str) -> Path:
    p = tmp / "merges.csv"
    p.write_text("code,into,reason\n" + text, encoding="utf-8")
    return p


def _base_rows() -> list[dict]:
    return [_row("01_011_01011001_1_0", "01011001", "train"), _row("01_011_01011001_1_1", "01011001", "train"),
            _row("06_013_06013003_2_0", "06013003", "test"), _row("06_013_06013003_3_0", "06013003", "train"),
            _row("07_014_07014002_4_0", "07014002", "val")]


def _derive(tmp: Path, rows: list[dict] | None = None) -> tuple[dict, Path, Path]:
    base = _make_base(tmp, rows or _base_rows())
    stats = d.derive(base, _merges(tmp, "06013003,07014002,같은 음식\n"), tmp, "aihub74-val-v2", mlflow_uri=None)
    return stats, base, tmp / "aihub74-val-v2"


def _read(out: Path) -> list[dict]:
    with open(out / "labels.csv", encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def test_merge_remaps_codes_and_keeps_representative(tmp_path: Path):
    stats, _base, out = _derive(tmp_path)
    rows = _read(out)
    assert {r["code"] for r in rows} == {"01011001", "07014002"}
    assert sum(r["code"] == "07014002" for r in rows) == 3
    classes = json.loads((out / "classes.json").read_text(encoding="utf-8"))
    assert set(classes) == {"01011001", "07014002"}
    assert classes["07014002"]["name"] == "두부부침" and classes["07014002"]["nutrition"]["kcal"] == 135.0
    assert classes["07014002"]["merged_from"] == ["06013003"] and "merged_from" not in classes["01011001"]
    assert stats["classes"] == 2 and stats["images"] == 5 and stats["base_version"] == "aihub74-val-v1"
    assert stats["merges"] == [{"code": "06013003", "into": "07014002", "name": "두부구이", "into_name": "두부부침", "images": 2}]
    assert stats["per_class"]["07014002"] == {"test": 1, "train": 1, "val": 1}


def test_split_is_inherited(tmp_path: Path):
    _stats, base, out = _derive(tmp_path)
    assert json.loads((out / "split.json").read_text()) == json.loads((base / "split.json").read_text())
    assert [(r["stem"], r["split"]) for r in _read(out)] == [(r["stem"], r["split"]) for r in _base_rows()]


def test_degenerate_boxes_are_blanked_and_counted(tmp_path: Path):
    rows = _base_rows()
    rows[0] = _row("01_011_01011001_1_0", "01011001", "train", food=(300, 200, 300, 200))  # 0크기
    rows[1] = _row("01_011_01011001_1_1", "01011001", "train", dish=(0, 0, 5, 400))         # 너비 5px
    stats, _base, out = _derive(tmp_path, rows)
    got = _read(out)
    assert got[0]["food_xmin"] == "" and got[0]["dish_xmax"] == "600"
    assert got[1]["dish_xmin"] == "" and got[1]["food_xmax"] == "500"
    assert stats["degenerate_boxes"] == {"food": 1, "dish": 1}


def test_invalid_merges_are_rejected(tmp_path: Path):
    classes = _classes()
    with pytest.raises(b.BuildError):
        d.merge_classes(classes, {"99999999": "07014002"})
    with pytest.raises(b.BuildError):
        d.load_merges(_merges(tmp_path, "06013003,07014002,a\n07014002,01011001,b\n"))
    with pytest.raises(b.BuildError):
        d.load_merges(_merges(tmp_path, "06013003,06013003,a\n"))
    with pytest.raises(b.BuildError):
        d.load_merges(_merges(tmp_path, "06013003,07014002,a\n06013003,01011001,b\n"))


def test_work_path_resolves_to_base_image(tmp_path: Path):
    _stats, base, out = _derive(tmp_path)
    for r, src in zip(_read(out), _base_rows()):
        assert (out / r["work_path"]).resolve() == (base / src["work_path"]).resolve()
        assert (out / r["work_path"]).read_bytes() == src["stem"].encode()


def test_repository_merges_table_is_valid():
    merges = d.load_merges(d.DEFAULT_MERGES)
    assert len(merges) == 4 and all(b.CODE_RE.match(c) and b.CODE_RE.match(i) for c, i in merges.items())
