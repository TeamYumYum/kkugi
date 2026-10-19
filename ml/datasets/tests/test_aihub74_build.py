"""aihub74_build 단위·소형 통합 테스트. 실제 AI Hub 데이터 없이 합성 입력으로 돈다(plans/S15P31E101-85.md 3장)."""

from __future__ import annotations

import csv
import json
import zipfile
from collections import Counter
from pathlib import Path

import pytest

import aihub74_build as b


# ----------------------------------------------------------------------------- 분할


def _stems(n_sets: int) -> list[str]:
    return [f"01_011_01011001_{160000000000000 + i}_{a}" for i in range(n_sets) for a in (0, 1)]


def test_split_keeps_angle_pair_together_and_is_stratified():
    stems = _stems(100)  # 세트 100개 = 사진 200장, 한 클래스
    split_map = b.assign_splits({"01011001": {b.set_id_of(s) for s in stems}})
    # 배정은 세트 id 단위로만 존재한다. 그래서 `_0`·`_1`은 같은 키를 찾아 같은 분할이 된다
    assert set(split_map) == {b.set_id_of(s) for s in stems} and len(split_map) == 100
    assert all(split_map[b.set_id_of(s[:-1] + "0")] == split_map[b.set_id_of(s[:-1] + "1")] for s in stems)
    counts = Counter(split_map[b.set_id_of(s)] for s in stems)
    assert counts == {"train": 160, "val": 20, "test": 20}  # 클래스 안에서 비율이 정확히 지켜진다


def test_split_handles_small_classes():
    split_map = b.assign_splits({"c": {f"s{i}" for i in range(7)}})
    counts = Counter(split_map.values())
    assert counts["train"] == 6 and counts["val"] == 1 and counts["test"] == 0  # 반올림: 5.6→6, 0.7→1, 나머지 0


def test_split_is_deterministic():
    sets = {"a": {b.set_id_of(s) for s in _stems(50)}}
    assert b.assign_splits(sets) == b.assign_splits(dict(sets))


def test_set_id_without_angle_suffix_is_unchanged():
    assert b.set_id_of("01_011_01011001_160273203821324") == "01_011_01011001_160273203821324"


# ----------------------------------------------------------------------------- 클래스


def _write_xlsx(path: Path, rows: list[list]) -> None:
    import openpyxl

    wb = openpyxl.Workbook()
    ws = wb.active
    ws.append(["음 식 명", "중량(g)", "에너지(kcal)", "탄수화물(g)", "당류(g)", "지방(g)", "단백질(g)", "칼슘(mg)",
               "인(mg)", "나트륨(mg)", "칼륨(mg)", "마그네슘(mg)", "철(mg)", "아연(mg)", "콜레스테롤(mg)", "트랜스지방(g)"])
    for r in rows:
        ws.append(r)
    wb.save(path)


def test_classes_from_xlsx_row_order(tmp_path: Path):
    x = tmp_path / "n.xlsx"
    _write_xlsx(x, [["쌀밥", "210", "334.8", "73.7", "0", "0.45", "5.76", "3.6", "126", "59.4", "146.7", "-", "0.36", "1.35", "0", "0"],
                    ["콩밥", 200, 322.9, 65.8, 0, 1.67, 8.43, 24.7, 126.9, 4.1, 258.4, 22.5, 1.74, 1.61, 0, 0],
                    ["보리밥", 200, 316.1, 70.6, 0, 0.14, 5.55, 6.7, 68.8, 4.5, 100.6, 0, 1.26, 1.41, 0, 0]])
    classes = b.load_classes(x, ["01012002", "01011001", "01012003"])  # 순서를 섞어 넣어도 오름차순으로 짝짓는다
    assert [classes[c]["name"] for c in ("01011001", "01012002", "01012003")] == ["쌀밥", "콩밥", "보리밥"]
    assert classes["01011001"]["serving_g"] == 210
    assert classes["01011001"]["nutrition"]["kcal"] == pytest.approx(334.8)
    assert classes["01011001"]["nutrition"]["magnesium_mg"] is None  # '-'
    assert set(classes["01012002"]["nutrition"]) == set(b.NUTRITION_KEYS)


def test_classes_fails_when_row_count_mismatch(tmp_path: Path):
    x = tmp_path / "n.xlsx"
    _write_xlsx(x, [["쌀밥", 210] + [0] * 14, ["콩밥", 200] + [0] * 14, ["보리밥", 200] + [0] * 14])
    with pytest.raises(b.BuildError) as e:
        b.load_classes(x, ["01011001", "01012002", "01012003", "01012004"])
    assert "3" in str(e.value) and "4" in str(e.value)


def test_name_check_restores_mojibake():
    assert b.restore_mojibake("└Γ░ε╣Σ") == "잡곡밥"
    classes = {"01012001": {"name": "기타잡곡밥"}, "03011006": {"name": "잣죽"}}
    mism = b.check_class_names(classes, {"01012001": Counter({"└Γ░ε╣Σ": 3, "오곡밥": 1}),
                                         "03011006": Counter({"잣국": 5})})
    assert [m["code"] for m in mism] == ["03011006"]


# ----------------------------------------------------------------------------- xml·상자

XML = """<annotation><filename>{stem}.jpg</filename><size><width>{w}</width><height>{h}</height><depth>3</depth></size>
<object><name>dish</name><bndbox><xmin>100</xmin><ymin>100</ymin><xmax>3900</xmax><ymax>2900</ymax></bndbox></object>
<object><name>{code}</name><bndbox><xmin>500</xmin><ymin>400</ymin><xmax>3500</xmax><ymax>2600</ymax></bndbox></object>
{extra}</annotation>"""


def test_parse_xml_picks_largest_non_dish_box():
    extra = "<object><name>01011001</name><bndbox><xmin>0</xmin><ymin>0</ymin><xmax>10</xmax><ymax>10</ymax></bndbox></object>"
    lb = b.parse_label_xml(XML.format(stem="s", w=4000, h=3000, code="잡곡밥", extra=extra), "01012001")
    assert lb.code == "01012001"  # 폴더 코드가 클래스다
    assert lb.food == b.Box(500, 400, 3500, 2600)
    assert lb.multi_food is True
    assert lb.names == ["잡곡밥"]


def test_scale_boxes_to_work_image():
    box = b.Box(500, 400, 3500, 2600).scaled(1024 / 4000, 1024, 768)
    assert box == b.Box(128, 102, 896, 666)
    assert b.Box(0, 0, 5000, 5000).scaled(1024 / 4000, 1024, 768) == b.Box(0, 0, 1024, 768)


# ----------------------------------------------------------------------------- 소형 통합


def _make_inputs(tmp: Path) -> tuple[list[Path], Path, Path]:
    from PIL import Image

    codes = ["01011001", "01012002"]
    stems = {c: [f"01_011_{c}_16000000000000{i}_{a}" for i in range(1) for a in (0, 1)] for c in codes}
    # 이미지 zip: 하나는 jpg 직접, 하나는 내부 zip(2중 구조)
    img_dir = tmp / "img"
    img_dir.mkdir()
    for c in codes:
        for s in stems[c]:
            Image.new("RGB", (2000, 1500), (120, 80, 40)).save(img_dir / f"{s}.jpg", quality=85)
    direct = tmp / "01.zip"
    with zipfile.ZipFile(direct, "w") as z:
        for s in stems[codes[0]]:
            z.write(img_dir / f"{s}.jpg", f"01/011/{codes[0]}/{s}.jpg")
    inner = tmp / "inner_02.zip"
    with zipfile.ZipFile(inner, "w", zipfile.ZIP_DEFLATED) as z:
        for s in stems[codes[1]]:
            z.write(img_dir / f"{s}.jpg", f"01/012/{codes[1]}/{s}.jpg")
    nested = tmp / "02_03.zip"
    with zipfile.ZipFile(nested, "w") as z:
        z.write(inner, "02.zip")
    inner.unlink()
    labels = tmp / "labels.zip"
    with zipfile.ZipFile(labels, "w") as z:
        for c in codes:
            for s in stems[c]:
                z.writestr(f"xml/{c}/{s}.xml", XML.format(stem=s, w=2000, h=1500, code=c, extra=""))
                z.writestr(f"txt/{c}/{s}.txt", "0 0.5 0.5 0.9 0.9\n1 0.5 0.5 0.7 0.7\n")
    xlsx = tmp / "n.xlsx"
    _write_xlsx(xlsx, [["쌀밥", 210, 334.8] + [0] * 13, ["콩밥", 200, 322.9] + [0] * 13])
    return [direct, nested], labels, xlsx


def test_build_small_fixture_end_to_end(tmp_path: Path):
    images, labels, xlsx = _make_inputs(tmp_path)
    stats = b.build(images, labels, xlsx, tmp_path / "out", workers=1, delete_zips=False, mlflow_uri=None)
    out = tmp_path / "out" / b.DATASET_VERSION
    assert stats["images"] == 4 and stats["classes"] == 2 and stats["resize_errors"] == {}
    assert (out / "classes.json").exists() and (out / "split.json").exists() and (out / "stats.json").exists()
    raw_entries = sorted(p.name for p in (out / "raw").iterdir())
    assert [n for n in raw_entries if not n.startswith(".")] == ["01011001", "01012002"]  # 내부 zip 폴더는 지워졌다
    assert ".extracted_01.zip" in raw_entries and ".extracted_02_03.zip" in raw_entries  # 재실행 건너뛰기 표시
    rows = list(csv.DictReader(open(out / "labels.csv", encoding="utf-8")))
    assert len(rows) == 4
    assert {r["split"] for r in rows if r["set_id"] == rows[0]["set_id"]} == {rows[0]["split"]}
    assert all(int(r["work_w"]) <= 1024 and int(r["work_h"]) <= 1024 for r in rows)
    # 상자가 원본보다 큰 좌표(3500 > 2000)라 작업본 너비로 잘린다
    assert int(rows[0]["food_xmax"]) == min(int(rows[0]["work_w"]), round(3500 * int(rows[0]["work_w"]) / 2000))
    assert int(rows[0]["food_xmin"]) == round(500 * int(rows[0]["work_w"]) / 2000)
    classes = json.loads((out / "classes.json").read_text(encoding="utf-8"))
    assert classes["01011001"]["name"] == "쌀밥" and classes["01012002"]["name"] == "콩밥"
    assert images[0].exists() and images[1].exists()  # 기본은 zip 보존
    assert stats["raw_images"] == 4
    assert stats["degenerate_boxes"] == {"food": 0, "dish": 0}

    # 재실행: 압축 해제·작업본을 건너뛰고 같은 결과를 낸다. raw_images도 전체 수를 유지한다
    stats2 = b.build(images, labels, xlsx, tmp_path / "out", workers=1, delete_zips=False, mlflow_uri=None)
    assert stats2["images"] == 4 and stats2["raw_images"] == 4
    assert json.loads((out / "split.json").read_text(encoding="utf-8")) == {r["set_id"]: r["split"] for r in rows}


def test_extract_resumes_after_interrupted_inner_zip(tmp_path: Path):
    """내부 zip을 푸는 도중 멈춘 상태(_inner에 zip 잔존, 바깥 표시 없음)에서 재실행하면 빠진 이미지 없이 복구한다."""
    images, _labels, _xlsx = _make_inputs(tmp_path)
    raw = tmp_path / "raw"
    # 1단계: 바깥 zip만 풀고(내부 zip은 _inner에 복사됨) 중단된 것처럼 흉내 낸다
    inner_zips = b._extract_one_zip(images[1], raw)
    assert len(inner_zips) == 1 and inner_zips[0].exists() and not (raw / "01012002").exists()
    assert not (raw / f".extracted_{images[1].name}").exists()  # 표시는 아직 없다
    # 2단계: 재실행 → 잔존 내부 zip을 먼저 풀고, 바깥 zip은 다시 열어도 jpg는 크기 일치로 건너뛴다
    n = b.extract_images(images, raw, delete_zips=False)
    assert n == 4
    assert sorted(p.name for p in raw.glob("*/*.jpg")) == sorted(
        f"01_011_{c}_160000000000000_{a}.jpg" for c in ("01011001", "01012002") for a in (0, 1))
    assert not (raw / "_inner").exists()  # 내부 zip은 지워지고 폴더도 정리된다
    assert (raw / f".extracted_{images[1].name}").exists()


def test_inner_zip_names_do_not_collide_between_outer_zips(tmp_path: Path):
    """바깥 zip 둘이 같은 이름의 내부 zip을 가져도 둘 다 풀린다."""
    from PIL import Image

    def make_outer(name: str, code: str) -> Path:
        img = tmp_path / f"{code}.jpg"
        Image.new("RGB", (64, 64)).save(img)
        inner = tmp_path / f"{name}_inner.zip"
        with zipfile.ZipFile(inner, "w") as z:
            z.write(img, f"{code}/01_011_{code}_160000000000001_0.jpg")
        outer = tmp_path / f"{name}.zip"
        with zipfile.ZipFile(outer, "w") as z:
            z.write(inner, "same.zip")  # 두 바깥 zip 모두 내부 이름이 same.zip
        return outer

    outers = [make_outer("A", "01011001"), make_outer("B", "01012002")]
    n = b.extract_images(outers, tmp_path / "raw", delete_zips=False)
    assert n == 2 and (tmp_path / "raw" / "01011001").exists() and (tmp_path / "raw" / "01012002").exists()


def test_expand_image_args_globs(tmp_path: Path):
    for n in ("a.zip", "b.zip"):
        (tmp_path / n).write_bytes(b"")
    assert b.expand_image_args([str(tmp_path / "*.zip")]) == [tmp_path / "a.zip", tmp_path / "b.zip"]
    assert b.expand_image_args([str(tmp_path / "a.zip")]) == [tmp_path / "a.zip"]
    with pytest.raises(b.BuildError):
        b.expand_image_args([str(tmp_path / "none-*.zip")])


def test_clean_box_threshold():
    assert b.clean_box(b.Box(0, 0, 7, 100)) is None and b.clean_box(b.Box(0, 0, 100, 7)) is None
    assert b.clean_box(b.Box(0, 0, 8, 8)) == b.Box(0, 0, 8, 8)
    assert b.clean_box(None) is None


def test_parse_xml_skips_object_with_missing_box_values():
    broken = "<object><name>01011001</name><bndbox><xmin>1</xmin><ymin>2</ymin></bndbox></object>"
    lb = b.parse_label_xml(XML.format(stem="s", w=100, h=100, code="01011001", extra=broken), "01011001")
    assert lb.food == b.Box(500, 400, 3500, 2600) and lb.multi_food is False
