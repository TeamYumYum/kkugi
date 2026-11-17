"""correction_compose 테스트. 합성 기준 입력·승인 쌍 데이터셋으로 돈다(S15P31E101-760 T1~T5, T8, 리뷰 F2·F4·F5·F7)."""

from __future__ import annotations

import csv
import json
import os
import shutil
from pathlib import Path

import pytest

import correction_compose as cc
from aihub74_build import LABEL_FIELDS, BuildError
from correction_build import CORRECTION_FIELDS, SOURCE

BASE_FIELDS = list(LABEL_FIELDS) + ["source", "bundle_id"]
MODEL = {"A001": "김치찌개", "A002": "된장 찌개", "A003": "계란후라이", "A004": "고구마피자(씬)", "A005": "고구마피자(팬)"}
LABEL_FOODS = ("label,source_id,food_name\n"
               "계란후라이,D109-417000000-0001,달걀부침(달걀후라이)\n"
               "고구마피자(씬),D302-120000000-0001,고구마피자 (밀키트)\n"
               "고구마피자(팬),D302-120000000-0001,고구마피자 (밀키트)\n")
# 승인 쌍 클래스: 같은 이름, 공백만 다른 이름, 대응표 이름, 대응 없음, 두 클래스에 대응
FOODS = {"food-1": "김치찌개", "food-2": "된장찌개", "food-3": "달걀부침(달걀후라이)", "food-4": "마라탕",
         "food-5": "고구마피자 (밀키트)"}


def symlinks_ok(tmp_path: Path) -> bool:
    try:
        (tmp_path / "probe-target").mkdir()
        os.symlink(tmp_path / "probe-target", tmp_path / "probe-link", target_is_directory=True)
        return True
    except OSError:
        return False


def copy_link(target: Path, link: Path) -> None:
    """심볼릭 링크를 만들 수 없는 환경(Windows 개발자 모드 꺼짐)에서 링크 대신 복사해 경로 해석만 확인한다."""
    shutil.copytree(target, link)


def write_csv(path: Path, fields, rows) -> None:
    with open(path, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=fields, lineterminator="\n")
        w.writeheader()
        w.writerows(rows)


def read_rows(path: Path) -> list[dict]:
    with open(path, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def make_base(tmp: Path, *, splits=("train", "val"), stats_extra=None) -> Path:
    d = tmp / "base"
    rows = []
    for code in MODEL:
        for split in splits:
            stem = f"{code}_{split}"
            (d / "work1024" / code).mkdir(parents=True, exist_ok=True)
            (d / "work1024" / code / f"{stem}.jpg").write_bytes(b"jpg")
            rows.append({"stem": stem, "set_id": stem, "code": code, "split": split, "raw_path": "",
                         "work_path": f"work1024/{code}/{stem}.jpg", "raw_w": 10, "raw_h": 10, "work_w": 10, "work_h": 10,
                         "dish_xmin": "", "dish_ymin": "", "dish_xmax": "", "dish_ymax": "",
                         "food_xmin": 1, "food_ymin": 1, "food_xmax": 9, "food_ymax": 9, "multi_food": 0,
                         "source": "aihub74", "bundle_id": f"b-{stem}"})
    write_csv(d / "labels.csv", BASE_FIELDS, rows)
    classes = {c: {"name": n, "serving_g": None, "nutrition": None} for c, n in MODEL.items()}
    (d / "classes.json").write_text(json.dumps(classes, ensure_ascii=False, indent=1), encoding="utf-8")
    stats = {"dataset_version": "aihub-union-split-v2+aihub242-v1", "split_version": "aihub-union-split-v2+aihub242-v1",
             "freeze_record_sha256": "f" * 64, "preprocessing": {"exif_transpose": True}, **(stats_extra or {})}
    (d / "stats.json").write_text(json.dumps(stats), encoding="utf-8")
    return d


def make_correction(tmp: Path, *, stats_extra=None, model_codes=None) -> Path:
    """음식마다 train·val·test 사진 한 장씩. 사진 인식 ID는 음식 번호 * 10 + 분할 순번이다."""
    d = tmp / "correction-v1"
    (d / "work1024").mkdir(parents=True)
    rows = []
    for code in FOODS:
        fid = int(code.split("-")[1])
        for i, split in enumerate(("train", "val", "test")):
            pid = fid * 10 + i
            (d / "work1024" / f"{pid}.jpg").write_bytes(b"jpg")
            rows.append({"stem": f"{pid}_r1", "set_id": str(pid), "code": code, "split": split, "raw_path": f"raw/{pid}.jpg",
                         "work_path": f"work1024/{pid}.jpg", "raw_w": 64, "raw_h": 48, "work_w": 64, "work_h": 48,
                         **{f"dish_{k}": "" for k in ("xmin", "ymin", "xmax", "ymax")},
                         "food_xmin": 2, "food_ymin": 3, "food_xmax": 40, "food_ymax": 30, "multi_food": 0,
                         "source": SOURCE, "region_no": 1, "corrected": 1, "deleted": 0,
                         "model_code": (model_codes or {}).get(pid, "")})
    write_csv(d / "labels.csv", CORRECTION_FIELDS, rows)
    classes = {c: {"name": n, "food_id": int(c.split("-")[1])} for c, n in FOODS.items()}
    (d / "classes.json").write_text(json.dumps(classes, ensure_ascii=False, indent=1), encoding="utf-8")
    stats = {"dataset_version": "correction-v1", "source": SOURCE, "input_sha256": "c" * 64,
             "preprocessing": {"exif_transpose": True},
             "split": {"inherited_from_sha256": None, "inherited_photos": 0, "new_photos": 15,
                       "previous_photos_absent": 0, "rule": "photo unit"},
             **(stats_extra or {})}
    (d / "stats.json").write_text(json.dumps(stats), encoding="utf-8")
    return d


@pytest.fixture
def world(tmp_path: Path) -> dict:
    model = tmp_path / "model-classes.json"
    model.write_text(json.dumps([{"index": i, "code": c, "name": n} for i, (c, n) in enumerate(MODEL.items())],
                                ensure_ascii=False), encoding="utf-8")
    foods = tmp_path / "photo-label-foods.csv"
    foods.write_text(LABEL_FOODS, encoding="utf-8")
    link = cc.symlink_dir if symlinks_ok(tmp_path) else copy_link
    return {"tmp": tmp_path, "base": make_base(tmp_path), "correction": make_correction(tmp_path), "classes": model,
            "foods": foods, "link": link}


def run(world: dict, out_name: str = "out", **kw) -> Path:
    out = world["tmp"] / out_name
    cc.compose(base_dir=kw.get("base", world["base"]), correction_dir=kw.get("correction", world["correction"]),
               classes=world["classes"], out=out, label_foods=world["foods"], link=kw.get("link", world["link"]))
    return out


# ----------------------------------------------------------------------------- T1


def test_maps_food_name_to_model_code(world):
    names = cc.load_model_classes(world["classes"])
    foods = cc.load_label_foods(world["foods"])
    assert cc.map_food("김치찌개", names, foods) == ("A001", None, ["A001"])  # 같은 이름
    assert cc.map_food("된장찌개", names, foods)[0] == "A002"  # 모델 이름에만 공백이 있다
    assert cc.map_food("김치 찌개", names, foods)[0] == "A001"  # 음식 이름에만 일반 공백이 있다
    assert cc.map_food("달걀부침(달걀후라이)", names, foods)[0] == "A003"  # 대응표 이름
    assert cc.map_food("마라탕", names, foods) == (None, "no_model_class", [])
    assert cc.map_food("고구마피자 (밀키트)", names, foods) == (None, "ambiguous_model_class", ["A004", "A005"])
    # 대응표의 food_name은 Spring CI가 시드 이름과 같다고 확인하는 값이라 공백을 지우지 않고 비교한다
    assert cc.map_food("고구마피자(밀키트)", names, foods)[1] == "no_model_class"
    # 인식 이름은 Spring처럼 모든 공백 문자(전각 공백 포함)를 지워 대응표 라벨과 비교한다
    assert cc.map_food("달걀부침(달걀후라이)", {"X": "계란　후라이"}, foods)[0] == "X"
    # 데이터셋 사전형 classes.json도 받는다
    assert cc.load_model_classes(world["base"] / "classes.json") == names


# ----------------------------------------------------------------------------- T2


def test_compose_appends_train_val_only(world):
    out = run(world)
    base_rows, rows = read_rows(world["base"] / "labels.csv"), read_rows(out / "labels.csv")
    assert [{k: r[k] for k in BASE_FIELDS} for r in rows[:len(base_rows)]] == base_rows
    assert all(r["correction_code"] == "" for r in rows[:len(base_rows)])
    added = rows[len(base_rows):]
    # 대응된 음식 셋(food-1·2·3)의 train·val 행만 더한다. test 행과 대응 없는 음식은 없다
    assert sorted((r["correction_code"], r["code"], r["split"]) for r in added) == [
        ("food-1", "A001", "train"), ("food-1", "A001", "val"), ("food-2", "A002", "train"), ("food-2", "A002", "val"),
        ("food-3", "A003", "train"), ("food-3", "A003", "val")]
    first = next(r for r in added if r["stem"] == "10_r1")
    assert first["work_path"] == "correction/work1024/10.jpg" and first["raw_path"] == "correction/raw/10.jpg"
    assert (first["food_xmin"], first["food_ymin"], first["food_xmax"], first["food_ymax"]) == ("2", "3", "40", "30")
    assert (out / "classes.json").read_bytes() == (world["base"] / "classes.json").read_bytes()
    stats = json.loads((out / "stats.json").read_text(encoding="utf-8"))
    base_stats = json.loads((world["base"] / "stats.json").read_text(encoding="utf-8"))
    assert stats["split_version"] == base_stats["split_version"]
    assert stats["freeze_record_sha256"] == base_stats["freeze_record_sha256"]
    assert stats["dataset_version"] == "aihub-union-split-v2+aihub242-v1+correction-v1"
    section = stats["correction"]
    assert section["dataset_version"] == "correction-v1" and section["input_sha256"] == "c" * 64
    assert section["rows_added"] == {"train": 3, "val": 3} and section["eval_rows"] == 3
    assert section["excluded_rows"] == {"no_model_class": {"train": 1, "val": 1, "test": 1},
                                        "ambiguous_model_class": {"train": 1, "val": 1, "test": 1}}
    assert section["mapping_summary"] == {"classes": 5, "mapped": 3, "no_model_class": 1, "ambiguous_model_class": 1}
    assert section["mapping"]["food-5"]["candidates"] == ["A004", "A005"]
    assert not (out / "BUILDING").exists()
    # 학습은 image_root(root/) / work_path로 사진을 찾는다. 기준 행과 승인 쌍 행이 모두 풀린다
    assert all((out / "root" / r["work_path"]).is_file() for r in rows)


# ----------------------------------------------------------------------------- T3


def test_compose_keeps_class_order_for_warm_start(world):
    out = run(world)
    rows = read_rows(out / "labels.csv")
    assert sorted({r["code"] for r in rows}) == sorted({r["code"] for r in read_rows(world["base"] / "labels.csv")})
    assert sorted({r["code"] for r in rows}) == [c["code"] for c in json.loads(world["classes"].read_text(encoding="utf-8"))]
    # `train_classifier.check_v2_dataset`의 조건: train·val 행만, stats의 split_version·freeze_record_sha256
    assert {r["split"] for r in rows} == {"train", "val"}
    pytest.importorskip("torch")  # 학습 스크립트는 torch를 불러온다. torch 없는 환경에서는 위 조건만 본다
    import hashlib
    import sys

    sys.path.insert(0, str(Path(cc.__file__).resolve().parents[1] / "training"))
    import train_classifier as tc

    cfg = {**tc.DEFAULTS, "dataset_dir": str(out), "image_root": str(out / "root"), "init_checkpoint": "x.pt",
           "dataset_labels_sha256": hashlib.sha256((out / "labels.csv").read_bytes()).hexdigest()}
    pins = tc.check_v2_dataset(cfg)
    assert pins["freeze_record"] == "f" * 64


# ----------------------------------------------------------------------------- T4


def test_compose_is_deterministic(world):
    a, b = run(world, "a"), run(world, "b")
    names = ("labels.csv", "classes.json", "stats.json", "correction-eval/labels.csv", "correction-eval/classes.json",
             "correction-eval/stats.json")
    for name in names:
        assert (a / name).read_bytes() == (b / name).read_bytes(), name
    text = (a / "stats.json").read_text(encoding="utf-8") + (a / "correction-eval/stats.json").read_text(encoding="utf-8")
    assert str(world["tmp"]) not in text and world["tmp"].as_posix() not in text  # 기계 경로를 쓰지 않는다


# ----------------------------------------------------------------------------- T5


def test_eval_set_has_only_test_rows(world):
    out = run(world)
    ev = out / "correction-eval"
    rows = read_rows(ev / "labels.csv")
    assert sorted((r["correction_code"], r["code"], r["split"]) for r in rows) == [
        ("food-1", "A001", "test"), ("food-2", "A002", "test"), ("food-3", "A003", "test")]
    # eval_classifier split은 데이터셋 폴더 / work_path로 사진을 찾는다
    assert all((ev / r["work_path"]).is_file() for r in rows)
    stats = json.loads((ev / "stats.json").read_text(encoding="utf-8"))
    assert stats["dataset_version"] == "correction-v1" and stats["input_sha256"] == "c" * 64 and stats["rows"] == 3
    assert stats["excluded_rows"] == {"no_model_class": 1, "ambiguous_model_class": 1}
    assert (ev / "classes.json").read_bytes() == (world["base"] / "classes.json").read_bytes()


# ----------------------------------------------------------------------------- T8


def test_refuses_base_with_test_rows_or_building(world):
    tmp = world["tmp"]
    with_test = make_base(tmp / "t", splits=("train", "val", "test"))
    with pytest.raises(BuildError, match="train·val이 아닌 행"):
        run(world, "o1", base=with_test)
    building = make_base(tmp / "b")
    (building / "BUILDING").write_text("x", encoding="utf-8")
    with pytest.raises(BuildError, match="BUILDING"):
        run(world, "o2", base=building)
    no_v2 = make_base(tmp / "n")
    (no_v2 / "stats.json").write_text(json.dumps({"dataset_version": "x"}), encoding="utf-8")
    with pytest.raises(BuildError, match="split_version"):
        run(world, "o3", base=no_v2)
    for name in ("o1", "o2", "o3"):
        assert not (tmp / name).exists()  # 출력을 쓰기 전에 멈춘다
    # CLI는 종료 코드 2로 끝난다
    code = cc.main(["--base", str(with_test), "--correction", str(world["correction"]), "--classes", str(world["classes"]),
                    "--label-foods", str(world["foods"]), "--out", str(tmp / "o4")])
    assert code == 2


def test_refuses_model_classes_that_change_class_order(world):
    """기준 모델 클래스가 기준 입력 코드와 다르면 이어 학습의 클래스 순서가 어긋나므로 거부한다."""
    world["classes"].write_text(json.dumps([{"index": 0, "code": "A001", "name": "김치찌개"}], ensure_ascii=False),
                                encoding="utf-8")
    with pytest.raises(BuildError, match="클래스 순서"):
        run(world)


def test_label_foods_rejects_what_spring_rejects(tmp_path: Path):
    path = tmp_path / "f.csv"
    for text in ("label,source_id\n", "label,source_id,food_name\n", "label,source_id,food_name\n가,1,\"나\"\n",
                 "label,source_id,food_name\n가 나,1,다\n가나,2,라\n"):
        path.write_text(text, encoding="utf-8")
        with pytest.raises(BuildError):
            cc.load_label_foods(path)


def test_comparison_key_matches_java_unicode_whitespace():
    """Java `(?U)\\s`는 유니코드 White_Space다. NBSP(U+00A0)·EM SPACE(U+2003)·전각 공백(U+3000)은 지우고(리뷰 F7),
    파이썬 `\\s`만 지우는 정보 분리 문자(U+001C~U+001F)와 폭 없는 공백(U+200B)은 남긴다."""
    assert cc.comparison_key("계란\u00a0후\u2003라\u3000이\t ") == "계란후라이"
    white_space = [0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680, *range(0x2000, 0x200B), 0x2028, 0x2029,
                   0x202F, 0x205F, 0x3000]
    assert [c for c in range(0x110000) if cc.comparison_key(chr(c)) == ""] == white_space
    for kept in ("\x1c", "\x1f", "\u200b", "\ufeff"):
        assert cc.comparison_key(kept) == kept
    foods = [cc.LabelFood("계란후라이", "D1", "달걀부침")]
    assert cc.map_food("달걀부침", {"X": "계란\u00a0후라이"}, foods)[0] == "X"
    assert cc.map_food("달걀부침", {"X": "계란\u2003후라이"}, foods)[0] == "X"


def test_refuses_sealed_merged_exif_mismatch_and_nonempty_out(world):
    """README가 약속한 나머지 거부 경로(리뷰 F2). 모두 출력을 쓰기 전에 멈춘다."""
    tmp = world["tmp"]
    sealed = tmp / "vision-sealed"
    with pytest.raises(BuildError, match="봉인 경로"):
        run(world, "vision-sealed/out")
    assert not sealed.exists()

    merged = make_base(tmp / "m", stats_extra={"correction": {"dataset_version": "correction-v0"}})
    with pytest.raises(BuildError, match="이미 승인 쌍을 합친"):
        run(world, "o-merged", base=merged)

    no_exif = make_base(tmp / "e", stats_extra={"preprocessing": {"exif_transpose": False}})
    with pytest.raises(BuildError, match="exif_transpose"):
        run(world, "o-exif", base=no_exif)
    for name in ("o-merged", "o-exif"):
        assert not (tmp / name).exists()

    nonempty = tmp / "o-nonempty"
    nonempty.mkdir()
    (nonempty / "keep.txt").write_text("사용자 파일", encoding="utf-8")
    with pytest.raises(BuildError, match="비어 있지 않다"):
        run(world, "o-nonempty")
    assert [q.name for q in nonempty.iterdir()] == ["keep.txt"]


def test_link_failure_leaves_out_rerunnable(world):
    """링크를 만들다 실패하면 이번 실행이 만든 출력을 지운다. 같은 --out으로 다시 돌리면 끝까지 간다(리뷰 F4)."""
    made = []

    def link_then_fail(target: Path, link: Path) -> None:
        if link.name == cc.CORRECTION_DIR:
            raise OSError("symlink not permitted")
        world["link"](target, link)
        made.append(link)

    with pytest.raises(BuildError, match="링크를 만들지 못했다"):
        run(world, "o", link=link_then_fail)
    assert made  # 기준 사진 폴더 링크는 만든 뒤에 실패했다
    assert not (world["tmp"] / "o").exists()
    # 링크 대상(기준·승인 쌍 사진)은 지우지 않는다
    assert (world["base"] / "work1024" / "A001" / "A001_train.jpg").is_file()
    assert (world["correction"] / "work1024" / "10.jpg").is_file()

    # 미리 만들어 둔 빈 출력 폴더는 빈 채로 남긴다
    empty = world["tmp"] / "o-empty"
    empty.mkdir()
    with pytest.raises(BuildError):
        run(world, "o-empty", link=link_then_fail)
    assert empty.is_dir() and not any(empty.iterdir())

    out = run(world, "o")
    assert (out / "labels.csv").is_file() and not (out / "BUILDING").exists()


def test_records_correction_split_inheritance(world):
    """승인 쌍 데이터셋이 이전 버전의 분할을 이어받았는지 합친 입력과 평가셋 stats.json에 남긴다(리뷰 F5)."""
    out = run(world)
    first = {"inherited_from_sha256": None, "inherited_photos": 0, "new_photos": 15}
    assert json.loads((out / "stats.json").read_text(encoding="utf-8"))["correction"]["correction_split"] == first
    assert json.loads((out / "correction-eval/stats.json").read_text(encoding="utf-8"))["correction_split"] == first

    inherited = {"inherited_from_sha256": "a" * 64, "inherited_photos": 12, "new_photos": 3}
    corr = make_correction(world["tmp"] / "v2", stats_extra={"split": {**inherited, "previous_photos_absent": 0}})
    out2 = run(world, "out2", correction=corr)
    assert json.loads((out2 / "stats.json").read_text(encoding="utf-8"))["correction"]["correction_split"] == inherited


def test_real_label_foods_csv_loads():
    """저장소의 backend 대응표를 기본값으로 읽는다."""
    entries = cc.load_label_foods(cc.LABEL_FOODS)
    assert any(e.label == "계란후라이" for e in entries)


def test_candidate_code_resolves_ambiguous_food(world):
    """회원이 고른 후보의 모델 코드가 기준 모델에 있으면 이름 대응보다 먼저 쓴다. 모르는 코드면 이름 대응으로 돌아간다."""
    tmp = world["tmp"]
    # 50: 모호한 고구마피자를 후보 A004(씬)에서 골랐다. 51: 기준 모델에 없는 코드라 이름 대응(모호)으로 빠진다
    world["correction"] = make_correction(tmp / "cc", model_codes={50: "A004", 51: "Z999", 12: "A001"})
    out = run(world)
    rows = read_rows(out / "labels.csv")
    added = [(r["stem"], r["code"], r["correction_code"]) for r in rows if r["correction_code"]]
    assert ("50_r1", "A004", "food-5") in added
    assert all(stem != "51_r1" for stem, _, _ in added)
    section = json.loads((out / "stats.json").read_text(encoding="utf-8"))["correction"]
    assert section["label_source"]["candidate_code"] == {"train": 1, "val": 0, "test": 1}
    assert section["excluded_rows"]["ambiguous_model_class"] == {"train": 0, "val": 1, "test": 1}
    eval_rows = read_rows(out / "correction-eval" / "labels.csv")
    assert ("12_r1", "A001") in [(r["stem"], r["code"]) for r in eval_rows]
