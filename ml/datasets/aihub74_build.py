"""AI Hub 74번(음식 이미지 및 영양정보 텍스트) 음식분류 검증 세트 → 학습용 데이터셋 빌드.

입력은 AI Hub에서 받은 zip 그대로다. 출력 루트 `<out>/aihub74-val-v1/`에 다음을 만든다.

- `raw/<code>/*.jpg`      원본 보관(zip에서 푼 그대로)
- `work1024/<code>/*.jpg` 긴 변 1024px 작업본. 학습은 이쪽을 읽는다
- `labels.csv`            사진 1장당 한 줄. 분할, 원본·작업본 크기, dish·food 상자(작업본 좌표)
- `split.json`            세트 id → 분할
- `classes.json`          코드 → 이름, 1인분 중량, 영양값(영양DB xlsx)
- `stats.json`            클래스별 수, 경고 목록

규칙의 근거는 `plans/vision-training-plan.md` 1.2~1.4절과 `plans/S15P31E101-85.md` 2장이다.

- 74번 일반 사진은 음식 1종당 "정위·측위 한 세트"가 `_0`·`_1`로 나뉘어 있다. 분할은 세트 id 단위다.
- 영양DB xlsx에는 코드 열이 없고 행 순서가 코드 오름차순과 같다(251/256 클래스에서 확인).
- v1은 EXIF 미적용 레거시 빌드다. 회전 사진의 XML 좌표 오류가 있으므로 신규 학습은 aihub74_orient.py의 v3를 사용한다.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import logging
import os
import re
import shutil
import sys
import time
import zipfile
from collections import Counter, defaultdict
from concurrent.futures import ProcessPoolExecutor
from dataclasses import asdict, dataclass
from pathlib import Path
from xml.etree import ElementTree

DATASET_VERSION = "aihub74-val-v1"
WORK_LONG_SIDE = 1024
JPEG_QUALITY = 90
SPLIT_BOUNDS = (80, 90)  # 0~79 train, 80~89 val, 90~99 test (세트 id 해시 % 100)
MIN_TEST_PER_CLASS = 15
MIN_BOX_PX = 8  # 작업본 좌표에서 너비·높이가 이보다 작은 상자는 라벨 오류로 보고 비운다(학습 `crop_box`와 같은 값)

CODE_RE = re.compile(r"^\d{8}$")
# xlsx 열 순서(헤더: 음식명, 중량(g), 에너지(kcal), 탄수화물(g), 당류(g), 지방(g), 단백질(g), 칼슘(mg), 인(mg),
# 나트륨(mg), 칼륨(mg), 마그네슘(mg), 철(mg), 아연(mg), 콜레스테롤(mg), 트랜스지방(g))
NUTRITION_KEYS = [
    "kcal", "carb_g", "sugar_g", "fat_g", "protein_g", "calcium_mg", "phosphorus_mg",
    "sodium_mg", "potassium_mg", "magnesium_mg", "iron_mg", "zinc_mg", "cholesterol_mg", "trans_fat_g",
]
LABEL_FIELDS = [
    "stem", "set_id", "code", "split", "raw_path", "work_path", "raw_w", "raw_h", "work_w", "work_h",
    "dish_xmin", "dish_ymin", "dish_xmax", "dish_ymax", "food_xmin", "food_ymin", "food_xmax", "food_ymax",
    "multi_food",
]

log = logging.getLogger("aihub74_build")


class BuildError(RuntimeError):
    """입력이 전제와 다를 때. 메시지에 실제 수치를 담는다."""


# ----------------------------------------------------------------------------- 분할


def set_id_of(stem: str) -> str:
    """`01_011_01011001_160273203821324_1` → `01_011_01011001_160273203821324`. 각도 접미사가 없으면 그대로."""
    return re.sub(r"_[01]$", "", stem)


def hash_key(set_id: str) -> tuple[int, str]:
    """세트 id의 결정적 정렬 키. 랜덤 시드 대신 해시를 써서 실행·머신이 달라도 같은 순서가 나온다. 동률은 id로 푼다.

    주의: 클래스 안 순위로 자르므로(`assign_splits`) 세트가 늘거나 줄면 경계에 있는 세트의 분할은 바뀔 수 있다.
    같은 입력에서는 항상 같다. 다음 데이터셋 버전은 이전 `split.json`을 이어받고 새 세트만 배정하는 방식으로 설계한다(-86·-89).
    """
    return int(hashlib.sha1(set_id.encode("utf-8")).hexdigest()[:8], 16), set_id


def assign_splits(sets_by_class: dict[str, set[str]]) -> dict[str, str]:
    """클래스마다 세트 id를 해시 순으로 늘어놓고 앞 80%를 train, 다음 10%를 val, 나머지를 test로 자른다(층화 분할).

    단순 `해시 % 100`은 클래스당 세트가 100개 안팎이면 test가 10~32개로 흔들려 15장 미만 클래스가 10%쯤 나왔다.
    클래스 안에서 순위로 자르면 비율이 정확히 지켜지고, 세트 단위라 `_0`·`_1` 쌍은 여전히 같은 분할이다.
    """
    split_map: dict[str, str] = {}
    for code in sorted(sets_by_class):
        ordered = sorted(sets_by_class[code], key=hash_key)
        n = len(ordered)
        n_train = round(n * SPLIT_BOUNDS[0] / 100)
        n_val = round(n * (SPLIT_BOUNDS[1] - SPLIT_BOUNDS[0]) / 100)
        for i, sid in enumerate(ordered):
            split_map[sid] = "train" if i < n_train else ("val" if i < n_train + n_val else "test")
    return split_map


# ----------------------------------------------------------------------------- 클래스(영양DB)


def _num(value: object) -> float | None:
    if value is None:
        return None
    s = str(value).strip()
    if s in ("", "-"):
        return None
    try:
        return float(s)
    except ValueError:
        return None


def load_classes(xlsx_path: Path, codes: list[str]) -> dict[str, dict]:
    """xlsx 2행부터를 코드 오름차순과 1:1로 짝짓는다. 행 수와 코드 수가 다르면 중단한다."""
    import openpyxl

    wb = openpyxl.load_workbook(xlsx_path, read_only=True, data_only=True)
    rows = [r for r in wb.worksheets[0].iter_rows(values_only=True)][1:]
    rows = [r for r in rows if r and r[0] is not None and str(r[0]).strip()]
    codes = sorted(codes)
    if len(rows) != len(codes):
        raise BuildError(f"영양DB 행 수 {len(rows)} ≠ 라벨 코드 수 {len(codes)}: 행 순서 매핑을 쓸 수 없다")
    classes: dict[str, dict] = {}
    for code, row in zip(codes, rows):
        values = list(row) + [None] * (16 - len(row))
        classes[code] = {
            "name": str(values[0]).strip(),
            "serving_g": _num(values[1]),
            "nutrition": {k: _num(v) for k, v in zip(NUTRITION_KEYS, values[2:16])},
        }
    return classes


def restore_mojibake(text: str) -> str:
    """cp949 바이트를 cp437로 잘못 읽은 문자열을 되돌린다. 복원이 안 되면 그대로 돌려준다."""
    try:
        return text.encode("cp437").decode("cp949")
    except (UnicodeEncodeError, UnicodeDecodeError):
        return text


def _norm_name(s: str) -> str:
    return re.sub(r"[\s()\[\]·,]", "", s)


def check_class_names(classes: dict[str, dict], xml_names: dict[str, Counter]) -> list[dict]:
    """xml에 한글 이름이 섞인 코드만 xlsx 이름과 대조한다. 불일치 목록을 돌려준다."""
    mismatches = []
    for code, counter in sorted(xml_names.items()):
        xlsx_name = _norm_name(classes[code]["name"]) if code in classes else ""
        names = [restore_mojibake(n) for n in counter]
        names = [n for n in names if re.search(r"[가-힣]", n)]
        if not names:
            continue
        if not any(_norm_name(n) == xlsx_name or _norm_name(n) in xlsx_name or xlsx_name in _norm_name(n) for n in names):
            mismatches.append({"code": code, "xlsx": classes.get(code, {}).get("name"), "xml": names[:3]})
    return mismatches


# ----------------------------------------------------------------------------- 라벨(xml)


@dataclass
class Box:
    xmin: int
    ymin: int
    xmax: int
    ymax: int

    def area(self) -> int:
        return max(0, self.xmax - self.xmin) * max(0, self.ymax - self.ymin)

    def scaled(self, ratio: float, w: int, h: int) -> "Box":
        clamp = lambda v, hi: min(max(int(round(v * ratio)), 0), hi)  # noqa: E731
        return Box(clamp(self.xmin, w), clamp(self.ymin, h), clamp(self.xmax, w), clamp(self.ymax, h))


def clean_box(box: Box | None) -> Box | None:
    """퇴화한 상자(0크기 등 `MIN_BOX_PX` 미만)는 None으로 바꾼다. 학습은 상자가 없으면 dish, 그것도 없으면 전체 사진을 쓴다."""
    if box is None or box.xmax - box.xmin < MIN_BOX_PX or box.ymax - box.ymin < MIN_BOX_PX:
        return None
    return box


@dataclass
class Label:
    code: str
    width: int
    height: int
    dish: Box | None
    food: Box | None
    multi_food: bool
    names: list[str]


def parse_label_xml(text: str, code: str) -> Label:
    """dish 상자와 'dish가 아닌 객체' 가운데 가장 큰 상자를 음식 상자로 잡는다. 클래스는 폴더 코드다."""
    root = ElementTree.fromstring(text)
    size = root.find("size")
    width = int(size.findtext("width")) if size is not None else 0
    height = int(size.findtext("height")) if size is not None else 0
    dish: Box | None = None
    foods: list[Box] = []
    names: list[str] = []
    for obj in root.findall("object"):
        name = (obj.findtext("name") or "").strip()
        bb = obj.find("bndbox")
        if bb is None:
            continue
        try:
            box = Box(*(int(float(bb.findtext(k))) for k in ("xmin", "ymin", "xmax", "ymax")))
        except (TypeError, ValueError):
            log.warning("상자 좌표 누락·오류(%s, %s): 객체 건너뜀", code, name)
            continue
        if name == "dish":
            dish = box
        else:
            foods.append(box)
            if not CODE_RE.match(name):
                names.append(name)
    food = max(foods, key=Box.area) if foods else None
    return Label(code, width, height, dish, food, len(foods) > 1, names)


def load_labels(label_zip: Path) -> tuple[dict[str, Label], dict[str, Counter]]:
    """`xml/<code>/<stem>.xml` 전부를 읽는다. 돌려주는 값: stem → Label, 코드 → xml 한글 이름 수."""
    labels: dict[str, Label] = {}
    xml_names: dict[str, Counter] = defaultdict(Counter)
    with zipfile.ZipFile(label_zip) as z:
        for info in z.infolist():
            parts = info.filename.split("/")
            if info.is_dir() or len(parts) < 3 or parts[0] != "xml" or not parts[-1].lower().endswith(".xml"):
                continue
            code = parts[1]
            if not CODE_RE.match(code):
                continue
            stem = Path(parts[-1]).stem
            try:
                label = parse_label_xml(z.read(info).decode("utf-8", "replace"), code)
            except ElementTree.ParseError as e:
                log.warning("xml 파싱 실패 %s: %s", info.filename, e)
                continue
            labels[stem] = label
            for n in label.names:
                xml_names[code][n] += 1
    return labels, xml_names


# ----------------------------------------------------------------------------- 이미지


def _copy_member(z: zipfile.ZipFile, info: zipfile.ZipInfo, dst: Path) -> None:
    """zip 항목을 임시 이름으로 쓴 뒤 `os.replace`한다. 중단되어도 잘린 파일이 최종 이름으로 남지 않는다."""
    dst.parent.mkdir(parents=True, exist_ok=True)
    tmp = dst.with_name(dst.name + ".part")
    with z.open(info) as src, open(tmp, "wb") as out:
        shutil.copyfileobj(src, out, 16 * 1024 * 1024)
    os.replace(tmp, dst)


def _extract_one_zip(zp: Path, raw_dir: Path) -> list[Path]:
    """zip 하나를 `raw/<code>/`로 푼다. 안에 있는 zip(2중 구조)은 `_inner/<바깥이름>__<내부이름>`으로 복사해 경로 목록으로 돌려준다."""
    inner_zips: list[Path] = []
    with zipfile.ZipFile(zp) as z:
        for info in z.infolist():
            if info.is_dir():
                continue
            name = info.filename
            if name.lower().endswith(".zip"):
                # 바깥 zip 이름을 접두사로 붙여 바깥 zip끼리 내부 zip 이름이 겹쳐도 덮어쓰지 않는다
                inner = raw_dir / "_inner" / f"{zp.stem}__{Path(name).name}"
                if not (inner.exists() and inner.stat().st_size == info.file_size):
                    _copy_member(z, info, inner)
                inner_zips.append(inner)
                continue
            if not name.lower().endswith((".jpg", ".jpeg")):
                continue
            stem = Path(name).stem
            code = stem.split("_")[2] if len(stem.split("_")) > 2 else "unknown"
            dst = raw_dir / code / (stem + ".jpg")
            if dst.exists() and dst.stat().st_size == info.file_size:
                continue
            _copy_member(z, info, dst)
    return inner_zips


def extract_images(image_zips: list[Path], raw_dir: Path, delete_zips: bool) -> int:
    """zip들을 `raw/<code>/`로 푼다. 바깥 zip의 완료 표시(`raw/.extracted_<이름>`)는 **내부 zip까지 모두 푼 뒤**에 찍는다.

    재실행: 표시가 있는 zip은 열지 않는다. 지난 실행이 내부 zip을 푸는 도중 멈췄으면 `_inner/`에 zip이 남아 있으므로
    먼저 그것부터 이어서 푼다. 내부 zip은 다 푼 뒤 지운다. 바깥 zip은 `--delete-zips`일 때만 지운다.
    돌려주는 값은 `raw/` 아래 jpg 수(재실행이어도 전체 수).
    """
    raw_dir.mkdir(parents=True, exist_ok=True)
    inner_dir = raw_dir / "_inner"
    leftovers = sorted(inner_dir.glob("*.zip")) if inner_dir.exists() else []
    for inner in leftovers:
        log.info("지난 실행에서 남은 내부 zip 이어서 해제 %s", inner.name)
        _extract_one_zip(inner, raw_dir)
        inner.unlink()
    for zp in image_zips:
        marker = raw_dir / f".extracted_{zp.name}"
        if marker.exists():
            log.info("압축 해제 건너뜀(완료 표시 있음) %s", zp.name)
            continue
        log.info("압축 해제 %s", zp.name)
        for inner in _extract_one_zip(zp, raw_dir):
            log.info("  내부 zip 해제 %s", inner.name)
            _extract_one_zip(inner, raw_dir)
            inner.unlink()
        marker.touch()
        if delete_zips:
            zp.unlink()
    if inner_dir.exists() and not any(inner_dir.iterdir()):
        inner_dir.rmdir()
    return sum(1 for p in raw_dir.glob("*/*.jpg") if p.parent.name != "_inner")


def resize_one(args: tuple[str, str]) -> tuple[str, int, int, int, int] | tuple[str, str]:
    """원본 1장 → 작업본. 돌려주는 값: (stem, raw_w, raw_h, work_w, work_h) 또는 (stem, 오류)."""
    src, dst = args
    try:
        from PIL import Image

        if Path(dst).exists():  # 재실행: 작업본이 손상되지 않았으면 크기만 읽고 건너뛴다
            try:
                with Image.open(dst) as work:
                    work.verify()  # 잘린 JPEG를 걸러낸다
                with Image.open(src) as raw, Image.open(dst) as work:
                    return Path(src).stem, raw.size[0], raw.size[1], work.size[0], work.size[1]
            except Exception:  # noqa: BLE001 - 손상이면 아래에서 다시 만든다
                pass
        with Image.open(src) as im:
            raw_w, raw_h = im.size
            im.draft("RGB", (WORK_LONG_SIDE, WORK_LONG_SIDE))  # JPEG 디코딩 단계에서 미리 줄여 빠르다
            im = im.convert("RGB")
            im.thumbnail((WORK_LONG_SIDE, WORK_LONG_SIDE), Image.Resampling.LANCZOS)
            Path(dst).parent.mkdir(parents=True, exist_ok=True)
            tmp = Path(dst).with_name(Path(dst).name + ".part")
            im.save(tmp, "JPEG", quality=JPEG_QUALITY, optimize=True)
            os.replace(tmp, dst)  # 중단되어도 잘린 파일이 최종 이름으로 남지 않는다
            return Path(src).stem, raw_w, raw_h, im.size[0], im.size[1]
    except Exception as e:  # noqa: BLE001 - 한 장의 실패가 전체를 멈추지 않게 한다
        return Path(src).stem, f"{type(e).__name__}: {e}"


# ----------------------------------------------------------------------------- 빌드


def build(image_zips: list[Path], label_zip: Path, xlsx: Path, out_root: Path, *, workers: int,
          delete_zips: bool, mlflow_uri: str | None) -> dict:
    out = out_root / DATASET_VERSION
    raw_dir, work_dir = out / "raw", f"{out}/work1024"
    out.mkdir(parents=True, exist_ok=True)
    logging.getLogger().addHandler(logging.FileHandler(out / "build.log", encoding="utf-8"))
    t0 = time.time()

    labels, xml_names = load_labels(label_zip)
    codes = sorted({lb.code for lb in labels.values()})
    log.info("라벨 %d장, 클래스 %d", len(labels), len(codes))
    classes = load_classes(xlsx, codes)
    name_mismatches = check_class_names(classes, xml_names)
    (out / "classes.json").write_text(json.dumps(classes, ensure_ascii=False, indent=1), encoding="utf-8")

    n_raw = extract_images(image_zips, raw_dir, delete_zips)
    log.info("원본 %d장", n_raw)

    jobs, unlabeled = [], []
    for code_dir in sorted(p for p in raw_dir.iterdir() if p.is_dir() and p.name != "_inner"):
        for img in sorted(code_dir.glob("*.jpg")):
            if img.stem not in labels:
                unlabeled.append(img.stem)
                continue
            dst = Path(work_dir) / code_dir.name / img.name
            jobs.append((str(img), str(dst)))
    log.info("작업본 생성 %d장 (라벨 없는 원본 %d장)", len(jobs), len(unlabeled))

    sizes: dict[str, tuple[int, int, int, int]] = {}
    errors: dict[str, str] = {}
    with ProcessPoolExecutor(max_workers=workers) as pool:
        for i, res in enumerate(pool.map(resize_one, jobs, chunksize=32), 1):
            if len(res) == 2:
                errors[res[0]] = res[1]
            else:
                sizes[res[0]] = res[1:]
            if i % 5000 == 0:
                log.info("  %d/%d", i, len(jobs))

    sets_by_class: dict[str, set[str]] = defaultdict(set)
    for src, _dst in jobs:
        stem = Path(src).stem
        if stem in sizes:
            sets_by_class[labels[stem].code].add(set_id_of(stem))
    split_map = assign_splits(sets_by_class)
    per_class: dict[str, Counter] = defaultdict(Counter)
    degenerate: Counter = Counter()
    rows = []
    for src, dst in jobs:
        stem = Path(src).stem
        if stem not in sizes:
            continue
        lb = labels[stem]
        raw_w, raw_h, work_w, work_h = sizes[stem]
        ratio = work_w / raw_w if raw_w else 1.0
        sid = set_id_of(stem)
        split = split_map[sid]
        per_class[lb.code][split] += 1
        dish = lb.dish.scaled(ratio, work_w, work_h) if lb.dish else None
        food = lb.food.scaled(ratio, work_w, work_h) if lb.food else None
        for kind, box in (("dish", dish), ("food", food)):
            if box is not None and clean_box(box) is None:
                degenerate[kind] += 1
        dish, food = clean_box(dish), clean_box(food)
        rows.append({
            "stem": stem, "set_id": sid, "code": lb.code, "split": split,
            "raw_path": os.path.relpath(src, out), "work_path": os.path.relpath(dst, out),
            "raw_w": raw_w, "raw_h": raw_h, "work_w": work_w, "work_h": work_h,
            **{f"dish_{k}": (getattr(dish, k) if dish else "") for k in ("xmin", "ymin", "xmax", "ymax")},
            **{f"food_{k}": (getattr(food, k) if food else "") for k in ("xmin", "ymin", "xmax", "ymax")},
            "multi_food": int(lb.multi_food),
        })
    with open(out / "labels.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=LABEL_FIELDS)
        w.writeheader()
        w.writerows(rows)
    (out / "split.json").write_text(json.dumps(split_map, ensure_ascii=False), encoding="utf-8")

    low_test = sorted(c for c in codes if per_class[c]["test"] < MIN_TEST_PER_CLASS)
    stats = {
        "dataset_version": DATASET_VERSION,
        "images": len(rows), "classes": len(codes), "raw_images": n_raw,
        "unlabeled_raw": len(unlabeled), "resize_errors": errors,
        "split_counts": dict(Counter(r["split"] for r in rows)),
        "per_class": {c: dict(per_class[c]) for c in codes},
        "classes_with_test_below_min": low_test,
        "no_food_box": sum(1 for r in rows if r["food_xmin"] == ""),
        "multi_food": sum(r["multi_food"] for r in rows),
        "degenerate_boxes": {"food": degenerate["food"], "dish": degenerate["dish"]},
        "xlsx_name_mismatches": name_mismatches,
        "elapsed_sec": round(time.time() - t0),
    }
    (out / "stats.json").write_text(json.dumps(stats, ensure_ascii=False, indent=1), encoding="utf-8")
    if low_test:
        log.warning("평가 분할이 %d장 미만인 클래스 %d개: %s", MIN_TEST_PER_CLASS, len(low_test), low_test[:10])
    if mlflow_uri:
        try:
            _log_to_mlflow(mlflow_uri, out, stats, source="aihub-74 validation")
        except Exception as e:  # noqa: BLE001 - 서버가 죽어 있어도 빌드 결과는 유효하다
            log.warning("MLflow 기록 실패(%s): %s", mlflow_uri, e)
    else:
        log.info("MLFLOW_TRACKING_URI 없음: MLflow 기록 건너뜀")
    return stats


def _log_to_mlflow(uri: str, out: Path, stats: dict, *, source: str) -> None:
    import mlflow

    version = stats["dataset_version"]
    mlflow.set_tracking_uri(uri)
    mlflow.set_experiment("datasets")
    with mlflow.start_run(run_name=version):
        mlflow.set_tags({"dataset_version": version, "source": source})
        mlflow.log_params({"long_side": WORK_LONG_SIDE, "split": "80/10/10 by set id", "classes": stats["classes"],
                           "images": stats["images"]})
        for name in ("stats.json", "classes.json", "split.json"):
            mlflow.log_artifact(str(out / name))
    log.info("MLflow 기록 완료 (%s)", uri)


def expand_image_args(patterns: list[str]) -> list[Path]:
    """`--images` 인자를 경로 목록으로 푼다. 글롭 패턴은 스크립트가 직접 펼친다(PowerShell·cmd는 펼치지 않는다)."""
    import glob

    paths: list[Path] = []
    for pat in patterns:
        matched = sorted(glob.glob(pat)) if any(ch in pat for ch in "*?[") else [pat]
        if not matched:
            raise BuildError(f"--images 패턴에 맞는 파일이 없다: {pat}")
        paths.extend(Path(m) for m in matched)
    return paths


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--images", nargs="+", required=True,
                   help="원천데이터 zip 경로 또는 글롭 패턴(예: '<폴더>/*.zip'). 셸이 펼치지 않아도 스크립트가 푼다")
    p.add_argument("--labels", required=True, type=Path, help="음식분류_라벨링_VAL zip")
    p.add_argument("--nutrition-xlsx", required=True, type=Path, help="44.음식분류 AI 데이터 영양DB.xlsx")
    p.add_argument("--out", required=True, type=Path, help="출력 루트. 그 아래 aihub74-val-v1/ 생성")
    p.add_argument("--workers", type=int, default=max(1, (os.cpu_count() or 2) - 2))
    p.add_argument("--delete-zips", action="store_true", help="푼 뒤 원본 zip 삭제(기본 보존)")
    a = p.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s", stream=sys.stdout)
    try:
        images = expand_image_args(a.images)
        stats = build(images, a.labels, a.nutrition_xlsx, a.out, workers=a.workers, delete_zips=a.delete_zips,
                      mlflow_uri=os.environ.get("MLFLOW_TRACKING_URI"))
    except BuildError as e:
        log.error("%s", e)
        return 2
    log.info("완료: 이미지 %d, 클래스 %d, 분할 %s, %d초", stats["images"], stats["classes"], stats["split_counts"],
             stats["elapsed_sec"])
    return 0


if __name__ == "__main__":
    sys.exit(main())
