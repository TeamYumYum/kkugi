"""aihub_union_build 테스트. 실제 데이터 없이 합성 zip·사진·라벨로 돈다(플랜 S15P31E101-234 3장 T1~T9)."""

from __future__ import annotations

import csv
import json
import os
import sys
import zipfile
from pathlib import Path

import pytest
from PIL import Image, ImageDraw

import aihub74_build as b
import aihub_union_build as u

CLASSES74 = {
    "01011001": {"name": "쌀밥", "serving_g": 210.0, "nutrition": {"kcal": 334.8}},
    "01011002": {"name": "잡곡밥", "serving_g": 200.0, "nutrition": {"kcal": 302.4}},
    "07014002": {"name": "두부부침", "serving_g": 150.0, "nutrition": {"kcal": 200.0}, "merged_from": ["06013003"]},
}
MAPPING = [
    ("A13001", "가자미구이", "own", ""),
    ("A13003", "광어회", "merge74", "01011002"),
    ("B11117", "크림떡볶이", "own", ""),
    ("B11036", "로제떡볶이", "merge71564", "B11117"),
    ("D10001", "아메리카노", "exclude", ""),
]
NUT = {"e": 96.6, "cal": 0.12, "sug": -99.0, "fat": 6.48, "pro": 8.84, "na": 192.8, "chol": 0.0, "total_sfa": 0.0, "total_tfa": 0.8}


def write_mapping(path: Path, rows=MAPPING) -> Path:
    with path.open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f)
        w.writerow(["code", "name", "group", "action", "into", "reason"])
        for code, name, action, into in rows:
            w.writerow([code, name, code[:3], action, into, ""])
    return path


def jpg_bytes(size=(64, 48), orientation=None, color="gray") -> bytes:
    import io

    im = Image.new("RGB", size, color)
    buf = io.BytesIO()
    if orientation:
        exif = im.getexif()
        exif[274] = orientation
        im.save(buf, "JPEG", exif=exif)
    else:
        im.save(buf, "JPEG")
    return buf.getvalue()


def xml74(w=64, h=48) -> str:
    return (f"<annotation><size><width>{w}</width><height>{h}</height></size>"
            "<object><name>dish</name><bndbox><xmin>2</xmin><ymin>2</ymin><xmax>62</xmax><ymax>46</ymax></bndbox></object>"
            "<object><name>food</name><bndbox><xmin>10</xmin><ymin>10</ymin><xmax>50</xmax><ymax>40</ymax></bndbox></object>"
            "</annotation>")


def json71(stem: str, w=64, h=48, nut=NUT, s_weight=45.3) -> str:
    return json.dumps({"data": {"image_info": {"file_name": stem + ".jpg", "width": w, "height": h, "s_weight": s_weight},
                                "2d_annotation": {"x": 10.0, "y": 10.0, "width": 40.0, "height": 30.0}, "nutrition": nut}},
                      ensure_ascii=False)


TRAIN74 = ["01_011_01011001_100_0", "01_011_01011001_100_1", "01_011_01011001_101_0", "06_013_06013003_102_0",
           "01_011_01011001_200_1", "01_011_01011002_103_0"]
VAL74 = ["01_011_01011001_200_0", "01_011_01011002_201_0", "07_014_07014002_202_0"]
V3_SPLIT = {"01_011_01011001_200": "test", "01_011_01011002_201": "val", "07_014_07014002_202": "train"}


def make_world(tmp: Path, *, extra_menu: tuple[str, str] | None = None) -> dict:
    """74 TRAIN·VAL zip과 라벨, v3 디렉터리, 71564 사진 디렉터리와 라벨 zip, 대응표를 만든다."""
    v3 = tmp / "v3"
    v3.mkdir(parents=True)
    (v3 / "classes.json").write_text(json.dumps(CLASSES74, ensure_ascii=False), encoding="utf-8")
    (v3 / "split.json").write_text(json.dumps(V3_SPLIT), encoding="utf-8")
    merges = tmp / "merges.csv"
    merges.write_text("code,into,reason\n06013003,07014002,같은 음식\n", encoding="utf-8")
    zips = {}
    for kind, stems in (("train", TRAIN74), ("val", VAL74)):
        img_zip, lab_zip = tmp / f"img_{kind}.zip", tmp / f"lab_{kind}.zip"
        with zipfile.ZipFile(img_zip, "w") as zi, zipfile.ZipFile(lab_zip, "w") as zl:
            for stem in stems:
                code = stem.split("_")[2]
                zi.writestr(f"{kind}/{code}/{stem}.jpg", jpg_bytes())
                zl.writestr(f"xml/{code}/{stem}.xml", xml74())
        zips[kind] = (img_zip, lab_zip)
    d71 = tmp / "71564"
    tl = tmp / "TL.zip"
    menus = [("A13001", "가자미구이", bundle, i) for bundle in range(1, 21) for i in (1, 2)]
    menus += [("A13003", "광어회", 1, 1), ("B11117", "크림떡볶이", 1, 1), ("B11036", "로제떡볶이", 1, 1), ("D10001", "아메리카노", 1, 1)]
    if extra_menu:
        menus.append((*extra_menu, 1, 1))
    with zipfile.ZipFile(tl, "w") as z:
        for menu, name, bundle, i in menus:
            stem = f"{menu[0]}_{menu[1:3]}_{menu}_{name}_{bundle:02d}_{i:02d}"
            p = d71 / "TS1" / menu / f"{stem}.jpg"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_bytes(jpg_bytes())
            z.writestr(f"TL1/{menu}/{stem}.json", json71(stem))
    mapping = write_mapping(tmp / "mapping.csv")
    return dict(aihub74_images=[zips["train"][0], zips["val"][0]], aihub74_train_labels=[zips["train"][1]],
                aihub74_val_labels=[zips["val"][1]], aihub74_v3=v3, aihub74_merges=merges, aihub71564_dir=d71,
                aihub71564_labels=[tl], mapping=mapping, out=tmp / "union", workers=1)


def read_rows(out: Path) -> list[dict]:
    with (out / "labels.csv").open(encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


@pytest.fixture
def built(tmp_path):
    world = make_world(tmp_path)
    stats = u.build(**world)
    return world, stats, read_rows(world["out"])


# T1
@pytest.mark.parametrize("rows,match", [
    (MAPPING + [("A13001", "중복", "own", "")], "두 번"),
    ([("A13001", "가자미구이", "rename", "")], "action"),
    ([("A13003", "광어회", "merge74", "99999999")], "74 클래스"),
    ([("B11117", "크림떡볶이", "merge71564", "A13001"), ("A13001", "가자미구이", "merge71564", "B11117")], "own"),
    ([("B11036", "로제떡볶이", "merge71564", "X99999")], "own"),
    ([("A13001", "가자미구이", "own", "01011001")], "into"),
])
def test_mapping_rejects_invalid(tmp_path, rows, match):
    with pytest.raises(b.BuildError, match=match):
        u.load_mapping(write_mapping(tmp_path / "m.csv", rows), CLASSES74)


# T2
def test_mapping_matches_label_menus(tmp_path):
    world = make_world(tmp_path, extra_menu=("C02999", "새빵"))
    with pytest.raises(b.BuildError, match="C02999 새빵"):
        u.build(**world)


# T3
def test_classes_union(built):
    world, stats, rows = built
    classes = json.loads((world["out"] / "classes.json").read_text(encoding="utf-8"))
    assert sorted(classes) == ["01011001", "01011002", "07014002", "A13001", "B11117"]
    assert stats["classes"] == 5 and len({v["name"] for v in classes.values()}) == 5
    assert classes["A13001"]["source"] == "aihub71564" and classes["01011001"]["source"] == "aihub74"
    assert classes["01011002"]["merged_from"] == ["A13003"] and classes["B11117"]["merged_from"] == ["B11036"]
    assert classes["07014002"]["merged_from"] == ["06013003"]  # 74 v2 병합 기록은 그대로
    assert classes["01011002"]["nutrition"] == CLASSES74["01011002"]["nutrition"]  # 합친 음식은 74 영양값
    assert not any("아메리카노" in r["stem"] for r in rows) and stats["aihub71564"]["excluded_menu_images"] == 1
    assert {r["code"] for r in rows if "로제떡볶이" in r["stem"]} == {"B11117"}


def test_duplicate_class_names_rejected():
    rules = {"A13001": u.MenuRule("A13001", "쌀밥", "own", "")}
    label = u.Label71564("A13001", "쌀밥", "A13001_01", 10, 10, None, None, dict.fromkeys(b.NUTRITION_KEYS))
    with pytest.raises(b.BuildError, match="쌀밥"):
        u.build_classes(CLASSES74, rules, {"s": label})


# T4
def test_aihub74_split_inherits_v3(built):
    _world, stats, rows = built
    split = {r["stem"]: r["split"] for r in rows}
    assert split["01_011_01011001_200_0"] == "test" and split["01_011_01011002_201_0"] == "val"
    assert split["07_014_07014002_202_0"] == "train"
    assert split["01_011_01011001_200_1"] == "test"  # TRAIN에 있지만 VAL 세트와 겹쳐 VAL 분할을 따른다
    assert all(split[s] == "train" for s in TRAIN74 if not s.startswith("01_011_01011001_200"))
    assert stats["aihub74"]["set_overlap_train_val"] == 1 and stats["aihub74"]["v3_test_images"] == 2
    assert {r["code"] for r in rows if r["stem"].startswith("06_013_06013003")} == {"07014002"}  # 74 v2 병합 반영


# T5
def test_aihub71564_bundle_split(built, tmp_path):
    world, _stats, rows = built
    fish = [r for r in rows if r["code"] == "A13001"]
    by_group: dict[str, set[str]] = {}
    for r in fish:
        by_group.setdefault(r["set_id"], set()).add(r["split"])
    assert len(by_group) == 20 and all(len(s) == 1 for s in by_group.values())
    counts = [sum(1 for s in by_group.values() if s == {k}) for k in ("train", "val", "test")]
    assert counts == [16, 2, 2]
    again = make_world(tmp_path / "again")
    u.build(**again)
    assert {r["stem"]: r["split"] for r in read_rows(again["out"])} == {r["stem"]: r["split"] for r in rows}


# T6
def test_aihub71564_exif_box(tmp_path):
    upright = Image.new("RGB", (160, 100), "blue")
    ImageDraw.Draw(upright).rectangle((20, 20, 69, 59), fill="red")
    raw = upright.transpose(Image.Transpose.ROTATE_90)  # EXIF 6이 정방향으로 되돌리는 원본
    exif = raw.getexif()
    exif[274] = 6
    raw.save(tmp_path / "raw.jpg", exif=exif, quality=100)
    job = u.Job("s", "aihub71564", "A13001", "A13001_01", "train", str(tmp_path / "raw.jpg"), str(tmp_path / "w" / "s.jpg"),
                160, 100, None, b.Box(20, 20, 70, 60), False)
    res = u.process_one(job)
    assert res["work"] == (160, 100) and res["counts"]["exif_6"] == 1
    food = res["food"]
    with Image.open(tmp_path / "w" / "s.jpg") as im:
        r, g, blue = im.crop((food.xmin + 5, food.ymin + 5, food.xmax - 5, food.ymax - 5)).resize((1, 1)).getpixel((0, 0))
    assert r > 200 and blue < 50
    raw_canvas = u.Job("t", "aihub71564", "A13001", "A13001_01", "train", str(tmp_path / "raw.jpg"),
                       str(tmp_path / "w" / "t.jpg"), 100, 160, None, b.Box(20, 20, 70, 60), False)
    assert u.process_one(raw_canvas)["excluded"] == "canvas_mismatch" and not (tmp_path / "w" / "t.jpg").exists()


def test_canvas_mismatch_counted_in_build(tmp_path):
    world = make_world(tmp_path)
    tl = world["aihub71564_labels"][0]
    stem = "B_11_B11117_크림떡볶이_01_01"
    with zipfile.ZipFile(tl) as z:
        entries = {n: z.read(n) for n in z.namelist()}
    with zipfile.ZipFile(tl, "w") as z:
        for n, data in entries.items():
            z.writestr(n, json71(stem, w=48, h=64) if n.endswith(stem + ".json") else data)
    stats = u.build(**world)
    assert stats["excluded"] == {"canvas_mismatch_aihub71564": 1}


def extracted_world(tmp_path: Path) -> tuple[dict, list[Path]]:
    world = make_world(tmp_path)
    train_dir = tmp_path / "extracted-train"
    val_dir = tmp_path / "extracted-val"
    for archive, target_dir in ((world["aihub74_images"][0], train_dir),
                                (world["aihub74_images"][1], val_dir)):
        with zipfile.ZipFile(archive) as z:
            for member in z.infolist():
                path = target_dir / member.filename
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(z.read(member))
    world["aihub74_images"] = []
    world["aihub74_extracted"] = [train_dir, val_dir]
    return world, [train_dir, val_dir]


def test_extracted_aihub74_images(tmp_path):
    world, (train_dir, val_dir) = extracted_world(tmp_path)
    png_stem = TRAIN74[0]
    jpg = next(train_dir.rglob(png_stem + ".jpg"))
    with Image.open(jpg) as image:
        image.save(jpg.with_suffix(".PNG"))
    jpg.unlink()
    jpeg_stem = VAL74[0]
    val_jpg = next(val_dir.rglob(jpeg_stem + ".jpg"))
    val_jpg.rename(val_jpg.with_suffix(".JPEG"))

    held = jpg.with_suffix(".held")
    png = jpg.with_suffix(".PNG")
    png.rename(held)
    with pytest.raises(b.BuildError, match="추출 이미지 1개 누락"):
        u.build(**world)
    held.rename(png)

    stats = u.build(**world)
    rows = read_rows(world["out"])
    rows74 = {r["stem"]: r for r in rows if r["source"] == "aihub74"}
    assert stats["aihub74"]["raw_images"] == len(TRAIN74) + len(VAL74)
    assert set(rows74) == set(TRAIN74 + VAL74)
    assert Path(world["out"] / rows74[png_stem]["raw_path"]).suffix == ".PNG"
    assert Path(world["out"] / rows74[jpeg_stem]["raw_path"]).suffix == ".JPEG"
    assert (world["out"] / rows74[png_stem]["work_path"]).suffix == ".jpg"
    assert rows74[VAL74[0]]["split"] == "test"


def test_extracted_aihub74_duplicate_stem(tmp_path):
    world, (train_dir, val_dir) = extracted_world(tmp_path)
    duplicate = next(train_dir.rglob(TRAIN74[0] + ".jpg"))
    (val_dir / duplicate.name).write_bytes(duplicate.read_bytes())
    with pytest.raises(b.BuildError, match="이미지 이름 중복"):
        u.build(**world)
    assert not (world["out"] / "stats.json").exists()


def test_extracted_aihub74_invalid_image(tmp_path):
    world, (train_dir, _val_dir) = extracted_world(tmp_path)
    damaged = next(train_dir.rglob(TRAIN74[0] + ".jpg"))
    damaged.write_bytes(b"damaged image")
    stats = u.build(**world)
    rows74 = {r["stem"] for r in read_rows(world["out"]) if r["source"] == "aihub74"}
    assert stats["error_count"] == 1
    assert TRAIN74[0] in stats["errors"]
    assert TRAIN74[0] not in rows74


# T7
def test_aihub71564_nutrition():
    texts = [json71("A_13_A13001_가자미구이_01_01"), json71("A_13_A13001_가자미구이_01_02"),
             json71("A_13_A13001_가자미구이_02_01", nut={**NUT, "e": 120.0})]
    labels = dict(u.parse_label_71564(t, f"x/A_13_A13001_가자미구이_0{i}_01.json") for i, t in enumerate(texts))
    assert len(labels) == 3 and {lb.group for lb in labels.values()} == {"A13001_00", "A13001_01", "A13001_02"}
    for lb in labels.values():
        assert set(lb.nutrition) == set(b.NUTRITION_KEYS) and lb.nutrition["sugar_g"] is None
    rules = {"A13001": u.MenuRule("A13001", "가자미구이", "own", "")}
    classes, inconsistent = u.build_classes(CLASSES74, rules, labels)
    fish = classes["A13001"]
    assert fish["nutrition"]["kcal"] == 96.6 and fish["nutrition"]["carb_g"] == 0.12 and fish["serving_g"] == 45.3
    assert fish["nutrition"]["calcium_mg"] is None and inconsistent == ["A13001"]


# T8
def test_resume_and_refuse(tmp_path):
    world = make_world(tmp_path)
    out = world["out"]
    out.mkdir()
    (out / "BUILDING").write_text("멈춘 빌드")
    done = out / "work1024" / "01011001" / "01_011_01011001_100_0.jpg"
    done.parent.mkdir(parents=True)
    Image.new("RGB", (64, 48), "green").save(done)
    before = done.stat().st_mtime_ns
    stats = u.build(**world)
    assert done.stat().st_mtime_ns == before and not (out / "BUILDING").exists() and stats["error_count"] == 0
    with pytest.raises(b.BuildError, match="완성"):
        u.build(**world)
    other = tmp_path / "other"
    other.mkdir()
    (other / "x.txt").write_text("관계없는 파일")
    with pytest.raises(b.BuildError, match="다른 파일"):
        u.build(**{**world, "out": other})


# T9
def test_training_reads_union(built, tmp_path):
    pytest.importorskip("torch")  # 학습 코드가 torch를 쓴다. torch 없는 환경(CI verify-ml)에서는 건너뛴다
    sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "training"))
    try:
        import train_classifier as tc
    finally:
        sys.path.pop(0)
    world, _stats, rows = built
    assert len(tc.read_labels(world["out"])) == len(rows)
    cfg = dict(tc.DEFAULTS, name="union", dataset_dir=str(world["out"]), exif_transpose=True, model="resnet18",
               pretrained=False, img_size=32, epochs=1, batch_size=2, num_workers=0, amp=False,
               head_warmup_epochs=0, warmup_epochs=0)
    result = tc.train(cfg, tmp_path / "runs")
    assert result["classes"] == 5
    with pytest.raises(tc.ConfigError, match="exif_transpose"):
        tc.train({**cfg, "name": "bad", "exif_transpose": False}, tmp_path / "runs")
    assert os.path.exists(tmp_path / "runs" / "union" / "model.onnx")
