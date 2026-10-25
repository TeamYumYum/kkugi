"""AI Hub 74번 전체(TRAIN·VAL)와 71564번(TRAIN·VAL)을 한 클래스 체계로 합친 음식분류 데이터셋을 만든다(S15P31E101-234).

출력 `<out>/`(새 디렉터리 전체 경로)에 74 v3와 같은 형식을 만든다. 학습 스크립트는 고치지 않고 읽는다.

- `raw74/<code>/*.jpg`      74번 원본 보관(zip에서 푼 그대로). 71564번 원본은 입력 디렉터리를 그대로 가리킨다
- `work1024/<class>/*.jpg`  EXIF 방향을 적용한 긴 변 1024px 작업본
- `labels.csv`              74 v3 열 + `source`(aihub74 | aihub71564). `set_id`는 74 세트 id 또는 71564 접시 id
- `split.json`              세트·접시 id → 분할
- `classes.json`            74 v2 396종 + 71564 자체 메뉴. `source`, `merged_from`
- `stats.json`              출처별 수, 제외 건수와 사유, 전처리 정책

규칙(근거는 `plans/S15P31E101-234.md` 2장):

- 71564 메뉴는 대응표 `aihub71564_mapping.csv`의 action대로 74 클래스에 합치거나(merge74), 다른 71564 메뉴에
  합치거나(merge71564), 자기 클래스가 되거나(own), 빠진다(exclude).
- 74번 VAL 세트는 v3 `split.json`의 분할을 이어받고 TRAIN 세트는 모두 train이다. 그래서 v3 test가 그대로 남는다.
- 71564번은 접시(메뉴 코드 + 묶음 번호) 단위로 TL·VL을 합쳐 클래스별 80/10/10으로 나눈다.
- 모든 사진에 EXIF 방향을 먼저 적용한다. 두 데이터셋 모두 상자 좌표는 정방향 기준이다. 라벨 크기가 정방향 크기와
  다르면 좌표 기준을 알 수 없으므로 그 사진은 빼고 건수를 남긴다.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import logging
import os
import sys
import time
import zipfile
from collections import Counter, defaultdict
from concurrent.futures import ProcessPoolExecutor
from dataclasses import dataclass
from pathlib import Path

from aihub74_build import (
    JPEG_QUALITY, LABEL_FIELDS, MIN_TEST_PER_CLASS, NUTRITION_KEYS, WORK_LONG_SIDE, Box, BuildError, assign_splits,
    clean_box, expand_image_args, extract_images, load_labels, set_id_of,
)

UNION_FIELDS = LABEL_FIELDS + ["source"]
ACTIONS = ("merge74", "merge71564", "own", "exclude")
# 71564 라벨 nutrition 키 → classes.json 영양 키. 74 영양 키 중 71564에 없는 항목은 비운다
NUTRITION_71564 = {"e": "kcal", "cal": "carb_g", "sug": "sugar_g", "fat": "fat_g", "pro": "protein_g",
                   "na": "sodium_mg", "chol": "cholesterol_mg", "total_tfa": "trans_fat_g"}
MISSING_71564 = -99  # 71564 라벨이 값이 없음을 나타내는 수
ROTATED = (5, 6, 7, 8)  # 가로·세로가 바뀌는 EXIF 방향
IMAGE_EXTS = (".jpg", ".jpeg", ".png")
MAX_ERRORS_LISTED = 200

log = logging.getLogger("aihub_union_build")


# ----------------------------------------------------------------------------- 대응표


@dataclass(frozen=True)
class MenuRule:
    code: str
    name: str
    action: str
    into: str

    @property
    def target(self) -> str | None:
        """이 메뉴 사진이 들어갈 클래스. exclude면 None."""
        return {"own": self.code, "exclude": None}.get(self.action, self.into)


def load_mapping(path: Path, classes74: dict[str, dict]) -> dict[str, MenuRule]:
    """대응표를 읽고 검사한다. merge71564는 own 메뉴만 가리킬 수 있어 연쇄가 생기지 않는다."""
    rules: dict[str, MenuRule] = {}
    with path.open(encoding="utf-8", newline="") as f:
        for r in csv.DictReader(f):
            rule = MenuRule(r["code"].strip(), r["name"].strip(), r["action"].strip(), (r.get("into") or "").strip())
            if rule.code in rules:
                raise BuildError(f"대응표에 같은 코드가 두 번 있다: {rule.code}")
            if rule.action not in ACTIONS:
                raise BuildError(f"알 수 없는 action {rule.action!r}: {rule.code}")
            rules[rule.code] = rule
    for rule in rules.values():
        if rule.action == "merge74" and rule.into not in classes74:
            raise BuildError(f"74 클래스에 없는 대상 {rule.into!r}: {rule.code} {rule.name}")
        if rule.action == "merge71564" and getattr(rules.get(rule.into), "action", None) != "own":
            raise BuildError(f"merge71564 대상은 own 메뉴여야 한다: {rule.code} → {rule.into!r}")
        if rule.action in ("own", "exclude") and rule.into:
            raise BuildError(f"{rule.action} 메뉴에 into가 있다: {rule.code}")
    return rules


def load_merges74(path: Path) -> dict[str, str]:
    with path.open(encoding="utf-8", newline="") as f:
        return {r["code"].strip(): r["into"].strip() for r in csv.DictReader(f)}


# ----------------------------------------------------------------------------- 71564 라벨(json)


@dataclass
class Label71564:
    menu: str
    name: str
    group: str  # 접시 id = 메뉴 코드 + 묶음 번호. 같은 접시를 여러 각도로 찍은 사진은 같은 분할에 둔다
    width: int
    height: int
    food: Box | None
    serving_g: float | None
    nutrition: dict[str, float | None]


def _value(v: object) -> float | None:
    if v is None or v == MISSING_71564:
        return None
    try:
        return float(v)
    except (TypeError, ValueError):
        return None


def parse_label_71564(text: str, filename: str) -> tuple[str, Label71564]:
    """파일 이름 `A_13_A13001_가자미구이_30_09` = 대분류_중분류_메뉴코드_이름_묶음_번호. 상자는 `2d_annotation`(x, y, 너비, 높이)."""
    stem = Path(filename).stem
    parts = stem.split("_")
    if len(parts) < 6:
        raise BuildError(f"71564 라벨 파일 이름 형식이 다르다: {filename}")
    menu, name, bundle = parts[2], "_".join(parts[3:-2]), parts[-2]
    data = json.loads(text)["data"]
    info, ann = data["image_info"], data.get("2d_annotation") or {}
    food = None
    if all(isinstance(ann.get(k), (int, float)) for k in ("x", "y", "width", "height")):
        x, y = ann["x"], ann["y"]
        food = Box(round(x), round(y), round(x + ann["width"]), round(y + ann["height"]))
    raw_nut = data.get("nutrition") or {}
    nutrition = {k: None for k in NUTRITION_KEYS}
    nutrition.update({key: _value(raw_nut.get(src)) for src, key in NUTRITION_71564.items()})
    return stem, Label71564(menu, name, f"{menu}_{bundle}", int(info.get("width") or 0), int(info.get("height") or 0),
                            food, _value(info.get("s_weight")), nutrition)


def load_labels_71564(label_zips: list[Path]) -> dict[str, Label71564]:
    labels: dict[str, Label71564] = {}
    for zp in label_zips:
        with zipfile.ZipFile(zp) as z:
            for info in z.infolist():
                if info.is_dir() or not info.filename.lower().endswith(".json"):
                    continue
                stem, label = parse_label_71564(z.read(info).decode("utf-8"), info.filename)
                labels[stem] = label
    return labels


# ----------------------------------------------------------------------------- 클래스


def _mode(values: list) -> object:
    """가장 많은 값. 동률은 문자열 순으로 풀어 실행마다 같다."""
    if not values:
        return None
    counts = Counter(values)
    return sorted(counts, key=lambda v: (-counts[v], str(v)))[0]


def build_classes(classes74: dict[str, dict], rules: dict[str, MenuRule],
                  labels71: dict[str, Label71564]) -> tuple[dict[str, dict], list[str]]:
    """74 클래스에 71564 own 메뉴를 더하고, 합쳐진 메뉴를 대상 클래스의 `merged_from`에 남긴다.
    돌려주는 값: 클래스, 영양값이 사진마다 다른 메뉴 목록."""
    classes = {code: {**v, "source": v.get("source", "aihub74")} for code, v in classes74.items()}
    by_menu: dict[str, list[Label71564]] = defaultdict(list)
    for label in labels71.values():
        by_menu[label.menu].append(label)
    inconsistent = []
    for rule in sorted(rules.values(), key=lambda r: r.code):
        if rule.action != "own" or rule.code not in by_menu:
            continue
        labs = by_menu[rule.code]
        if len({(lb.serving_g, *(lb.nutrition[k] for k in NUTRITION_KEYS)) for lb in labs}) > 1:
            inconsistent.append(rule.code)
        classes[rule.code] = {
            "name": rule.name,
            "serving_g": _mode([lb.serving_g for lb in labs]),
            "nutrition": {k: _mode([lb.nutrition[k] for lb in labs]) for k in NUTRITION_KEYS},
            "source": "aihub71564",
        }
    for rule in sorted(rules.values(), key=lambda r: r.code):
        if rule.action in ("merge74", "merge71564") and rule.code in by_menu and rule.into in classes:
            merged = list(classes[rule.into].get("merged_from", []))
            classes[rule.into]["merged_from"] = merged + [rule.code]
    names = Counter(v["name"] for v in classes.values())
    dup = sorted(n for n, k in names.items() if k > 1)
    if dup:  # 서빙(vision_service)은 이름이 겹치는 classes.json을 거부한다
        raise BuildError(f"클래스 이름이 겹친다: {dup[:10]}")
    return classes, inconsistent


# ----------------------------------------------------------------------------- 이미지


@dataclass
class Job:
    stem: str
    source: str
    cls: str
    set_id: str
    split: str
    src: str
    dst: str
    label_w: int
    label_h: int
    dish: Box | None
    food: Box | None
    multi_food: bool


def _existing_work(dst: Path) -> tuple[int, int] | None:
    """재실행: 손상되지 않은 작업본이 있으면 크기를 돌려준다."""
    from PIL import Image

    if not dst.exists():
        return None
    try:
        with Image.open(dst) as work:
            work.verify()  # 잘린 JPEG를 걸러낸다
        with Image.open(dst) as work:
            return work.size
    except Exception:  # noqa: BLE001 - 손상이면 다시 만든다
        return None


def process_one(job: Job) -> dict:
    """원본 1장 → EXIF 정방향 작업본과 작업본 좌표의 상자. 라벨 크기가 정방향 크기와 다르면 작업본을 만들지 않는다."""
    from PIL import Image, ImageOps

    counts: Counter = Counter()
    try:
        with Image.open(job.src) as raw:
            raw_w, raw_h = raw.size
            orientation = raw.getexif().get(274, 1)
            w, h = (raw_h, raw_w) if orientation in ROTATED else (raw_w, raw_h)
            counts[f"exif_{orientation}"] += 1
            if job.label_w and job.label_h:
                if (job.label_w, job.label_h) != (w, h):
                    return {"stem": job.stem, "excluded": "canvas_mismatch", "counts": counts}
            else:
                counts["inferred_label_size"] += 1
            dst = Path(job.dst)
            size = _existing_work(dst)
            if size is None:
                raw.draft("RGB", (WORK_LONG_SIDE, WORK_LONG_SIDE))  # JPEG 디코딩 단계에서 미리 줄여 빠르다
                im = ImageOps.exif_transpose(raw).convert("RGB")
                im.thumbnail((WORK_LONG_SIDE, WORK_LONG_SIDE), Image.Resampling.LANCZOS)
                dst.parent.mkdir(parents=True, exist_ok=True)
                tmp = dst.with_name(dst.name + ".part")
                im.save(tmp, "JPEG", quality=JPEG_QUALITY, optimize=True)
                os.replace(tmp, dst)  # 중단되어도 잘린 파일이 최종 이름으로 남지 않는다
                size = im.size
    except Exception as e:  # noqa: BLE001 - 한 장의 실패가 전체를 멈추지 않게 한다
        return {"stem": job.stem, "error": f"{type(e).__name__}: {e}", "counts": counts}
    ww, wh = size
    boxes = {}
    for kind, box in (("dish", job.dish), ("food", job.food)):
        if box is not None:
            if box.xmin < 0 or box.ymin < 0 or box.xmax > w or box.ymax > h:
                counts[f"clipped_{kind}"] += 1
            # 썸네일 반올림 때문에 축마다 따로 비율을 쓴다(v3 aihub74_orient와 같은 계산)
            values = (round(box.xmin * ww / w), round(box.ymin * wh / h), round(box.xmax * ww / w), round(box.ymax * wh / h))
            box = clean_box(Box(*(max(0, min(v, bound)) for v, bound in zip(values, (ww, wh, ww, wh)))))
            if box is None:
                counts[f"degenerate_{kind}"] += 1
        boxes[kind] = box
    return {"stem": job.stem, "raw": (raw_w, raw_h), "work": (ww, wh), **boxes, "counts": counts}


def _relpath(path: str, start: Path) -> str:
    try:
        return os.path.relpath(path, start)
    except ValueError:  # Windows에서 드라이브가 다르면 상대 경로가 없다
        return str(Path(path).resolve())


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


# ----------------------------------------------------------------------------- 빌드


def prepare_out(out: Path) -> None:
    """새 디렉터리를 만들거나, 멈춘 빌드(`BUILDING`)를 이어받는다. 완성된 데이터셋과 관계없는 디렉터리는 거부한다."""
    if (out / "stats.json").exists():
        raise BuildError(f"이미 완성된 데이터셋이다. 덮어쓰지 않는다: {out}")
    if out.exists() and any(out.iterdir()) and not (out / "BUILDING").exists():
        raise BuildError(f"출력 경로에 다른 파일이 있다. 새 경로를 쓴다: {out}")
    out.mkdir(parents=True, exist_ok=True)
    (out / "BUILDING").write_text("incomplete until stats.json exists", encoding="utf-8")


def build(*, aihub74_images: list[Path], aihub74_train_labels: list[Path], aihub74_val_labels: list[Path],
          aihub74_v3: Path, aihub74_merges: Path, aihub71564_dir: Path, aihub71564_labels: list[Path],
          mapping: Path, out: Path, workers: int, mlflow_uri: str | None = None,
          aihub74_extracted: list[Path] | None = None) -> dict:
    t0 = time.time()
    if bool(aihub74_images) == bool(aihub74_extracted):
        raise BuildError("74번 이미지는 원본 ZIP 또는 추출 디렉터리 중 하나만 지정한다")
    out = out.resolve()
    prepare_out(out)
    logging.getLogger().addHandler(logging.FileHandler(out / "build.log", encoding="utf-8"))

    classes74 = json.loads((aihub74_v3 / "classes.json").read_text(encoding="utf-8"))
    v3_split = json.loads((aihub74_v3 / "split.json").read_text(encoding="utf-8"))
    merges74 = load_merges74(aihub74_merges)
    rules = load_mapping(mapping, classes74)

    # --- 라벨
    labels74, train_sets, val_sets = {}, set(), set()
    for zips, sets in ((aihub74_train_labels, train_sets), (aihub74_val_labels, val_sets)):
        for zp in zips:
            labs, _ = load_labels(zp)
            labels74.update(labs)
            sets.update(set_id_of(stem) for stem in labs)
    labels71 = load_labels_71564(aihub71564_labels)
    unknown = sorted({f"{lb.menu} {lb.name}" for lb in labels71.values() if lb.menu not in rules})
    if unknown:
        raise BuildError(f"대응표에 없는 71564 메뉴 {len(unknown)}개: {unknown[:10]}")
    log.info("라벨 74 %d장(TRAIN 세트 %d, VAL 세트 %d), 71564 %d장", len(labels74), len(train_sets), len(val_sets), len(labels71))
    classes, inconsistent = build_classes(classes74, rules, labels71)

    # --- 74번: 원본 해제와 작업 목록
    if aihub74_extracted:
        image_paths = []
        paths_by_stem: dict[str, Path] = {}
        for root in aihub74_extracted:
            if not root.is_dir():
                raise BuildError(f"74번 추출 디렉터리가 없다: {root}")
            for img in root.rglob("*"):
                if not img.is_file() or img.suffix.lower() not in IMAGE_EXTS:
                    continue
                previous = paths_by_stem.get(img.stem)
                if previous is not None:
                    raise BuildError(f"74번 이미지 이름 중복: {img.stem} ({previous}, {img})")
                paths_by_stem[img.stem] = img
                image_paths.append(img)
        image_paths.sort()
        n_raw74 = len(image_paths)
        missing = sorted(set(labels74) - set(paths_by_stem))
        if missing:
            raise BuildError(f"74번 추출 이미지 {len(missing)}개 누락(라벨 기준): {missing[:10]}")
    else:
        raw74 = out / "raw74"
        n_raw74 = extract_images(aihub74_images, raw74, delete_zips=False)
        image_paths = sorted(raw74.glob("*/*.jpg"))
    jobs: list[Job] = []
    a74: Counter = Counter()
    for img in image_paths:
        label = labels74.get(img.stem)
        if label is None:
            a74["unlabeled_raw"] += 1
            continue
        cls = merges74.get(label.code, label.code)
        if cls not in classes:
            raise BuildError(f"74 코드 {label.code}가 v3 클래스에 없다: {img.stem}")
        sid = set_id_of(img.stem)
        if sid in val_sets:
            split = v3_split.get(sid)
            if split is None:
                a74["val_sets_missing_in_v3"] += 1
                split = "train"
        else:
            split = "train"
        jobs.append(Job(img.stem, "aihub74", cls, sid, split, str(img), str(out / "work1024" / cls / (img.stem + ".jpg")),
                        label.width, label.height, label.dish, label.food, label.multi_food))
    a74["set_overlap_train_val"] = len(train_sets & val_sets)

    # --- 71564번: 작업 목록과 접시 단위 분할
    a71: Counter = Counter()
    pending: list[tuple[Path, Label71564, str]] = []
    seen: set[str] = set()
    for img in sorted(p for p in aihub71564_dir.rglob("*") if p.suffix.lower() in IMAGE_EXTS):
        label = labels71.get(img.stem)
        if label is None:
            a71["unlabeled_images"] += 1
            continue
        if img.stem in seen:
            a71["duplicate_stems"] += 1
            continue
        seen.add(img.stem)
        cls = rules[label.menu].target
        if cls is None:
            a71["excluded_menu_images"] += 1
            continue
        pending.append((img, label, cls))
    groups_by_class: dict[str, set[str]] = defaultdict(set)
    for _img, label, cls in pending:
        groups_by_class[cls].add(label.group)
    split71 = assign_splits(groups_by_class)
    for img, label, cls in pending:
        jobs.append(Job(img.stem, "aihub71564", cls, label.group, split71[label.group], str(img),
                        str(out / "work1024" / cls / (img.stem + ".jpg")), label.width, label.height, None, label.food, False))
    log.info("작업본 %d장(74 %d, 71564 %d)", len(jobs), sum(j.source == "aihub74" for j in jobs), len(pending))

    # --- 작업본과 labels.csv
    corrections: Counter = Counter()
    excluded: Counter = Counter()
    errors: dict[str, str] = {}
    rows = []
    with ProcessPoolExecutor(max_workers=workers) as pool:
        for i, (job, res) in enumerate(zip(jobs, pool.map(process_one, jobs, chunksize=64)), 1):
            corrections.update(res["counts"])
            if "error" in res:
                errors[job.stem] = res["error"]
            elif "excluded" in res:
                excluded[f"{res['excluded']}_{job.source}"] += 1
            else:
                dish, food = res["dish"], res["food"]
                rows.append({
                    "stem": job.stem, "set_id": job.set_id, "code": job.cls, "split": job.split,
                    "raw_path": _relpath(job.src, out), "work_path": _relpath(job.dst, out),
                    "raw_w": res["raw"][0], "raw_h": res["raw"][1], "work_w": res["work"][0], "work_h": res["work"][1],
                    **{f"dish_{k}": (getattr(dish, k) if dish else "") for k in ("xmin", "ymin", "xmax", "ymax")},
                    **{f"food_{k}": (getattr(food, k) if food else "") for k in ("xmin", "ymin", "xmax", "ymax")},
                    "multi_food": int(job.multi_food), "source": job.source,
                })
            if i % 10000 == 0:
                log.info("  %d/%d", i, len(jobs))
    with (out / "labels.csv").open("w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=UNION_FIELDS)
        w.writeheader()
        w.writerows(rows)
    split_map = {r["set_id"]: r["split"] for r in rows}
    (out / "split.json").write_text(json.dumps(split_map, ensure_ascii=False), encoding="utf-8")
    used = {r["code"] for r in rows}
    (out / "classes.json").write_text(
        json.dumps({c: v for c, v in sorted(classes.items()) if c in used}, ensure_ascii=False, indent=1), encoding="utf-8")

    # --- 통계
    menus_with_images = {label.menu for _img, label, _cls in pending}
    per_class: dict[str, Counter] = defaultdict(Counter)
    by_source: dict[str, Counter] = defaultdict(Counter)
    for r in rows:
        per_class[r["code"]][r["split"]] += 1
        per_class[r["code"]][r["source"]] += 1
        by_source[r["source"]][r["split"]] += 1
    stats = {
        "dataset_version": out.name,
        "images": len(rows), "classes": len(used),
        "split_counts": dict(Counter(r["split"] for r in rows)),
        "source_counts": {s: dict(c) for s, c in sorted(by_source.items())},
        "aihub74": {**dict(a74), "raw_images": n_raw74, "label_images": len(labels74), "train_sets": len(train_sets),
                    "val_sets": len(val_sets), "v3_test_images": sum(1 for r in rows if r["source"] == "aihub74"
                                                                     and r["split"] == "test")},
        "aihub71564": {**dict(a71), "label_images": len(labels71),
                       "menus_without_images": sorted(c for c, r in rules.items()
                                                      if r.target and c not in menus_with_images),
                       "nutrition_inconsistent_menus": inconsistent},
        "excluded": dict(excluded),
        "errors": dict(list(errors.items())[:MAX_ERRORS_LISTED]), "error_count": len(errors),
        "corrections": dict(corrections),
        "classes_with_test_below_min": sorted(c for c in used if per_class[c]["test"] < MIN_TEST_PER_CLASS),
        "per_class": {c: dict(per_class[c]) for c in sorted(used)},
        "preprocessing": {"exif_transpose": True, "annotation_canvas": "upright",
                          "label_size_mismatch_policy": "exclude image", "missing_label_size_policy": "assume upright",
                          "work_long_side": WORK_LONG_SIDE, "jpeg_quality": JPEG_QUALITY},
        "inputs": {"aihub74_v3": aihub74_v3.name, "mapping_sha256": _sha256(mapping),
                   "aihub74_merges_sha256": _sha256(aihub74_merges)},
        "elapsed_sec": round(time.time() - t0),
    }
    (out / "stats.json").write_text(json.dumps(stats, ensure_ascii=False, indent=1), encoding="utf-8")
    (out / "BUILDING").unlink()
    if mlflow_uri:
        try:
            _log_to_mlflow(mlflow_uri, out, stats)
        except Exception as e:  # noqa: BLE001 - 서버가 죽어 있어도 빌드 결과는 유효하다
            log.warning("MLflow 기록 실패(%s): %s", mlflow_uri, e)
    return stats


def _log_to_mlflow(uri: str, out: Path, stats: dict) -> None:
    import mlflow

    mlflow.set_tracking_uri(uri)
    mlflow.set_experiment("datasets")
    with mlflow.start_run(run_name=stats["dataset_version"]):
        mlflow.set_tags({"dataset_version": stats["dataset_version"], "source": "aihub-74 train+val, aihub-71564 train+val"})
        mlflow.log_params({"long_side": WORK_LONG_SIDE, "classes": stats["classes"], "images": stats["images"],
                           "split": "74 VAL=v3, 74 TRAIN=train, 71564 80/10/10 by plate"})
        for name in ("stats.json", "classes.json", "split.json"):
            mlflow.log_artifact(str(out / name))


def main(argv: list[str] | None = None) -> int:
    here = Path(__file__).resolve().parent
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sources = p.add_mutually_exclusive_group(required=True)
    sources.add_argument("--aihub74-images", nargs="+", help="74 TRAIN·VAL 원천 zip 경로 또는 글롭 패턴")
    sources.add_argument("--aihub74-extracted", nargs="+", type=Path, help="74 TRAIN·VAL 이미지가 들어 있는 추출 디렉터리")
    p.add_argument("--aihub74-train-labels", nargs="+", required=True, type=Path, help="음식분류_라벨링_TRAIN zip")
    p.add_argument("--aihub74-val-labels", nargs="+", required=True, type=Path, help="음식분류_라벨링_VAL zip")
    p.add_argument("--aihub74-v3", required=True, type=Path, help="aihub74-val-v3 디렉터리(classes.json·split.json)")
    p.add_argument("--aihub74-merges", type=Path, default=here / "aihub74_merges.csv")
    p.add_argument("--aihub71564-dir", required=True, type=Path, help="71564 TS·VS를 푼 디렉터리")
    p.add_argument("--aihub71564-labels", nargs="+", required=True, type=Path, help="71564 TL.zip, VL.zip")
    p.add_argument("--mapping", type=Path, default=here / "aihub71564_mapping.csv")
    p.add_argument("--out", required=True, type=Path, help="새 데이터셋 디렉터리 전체 경로(예: .../aihub-union-v1)")
    p.add_argument("--workers", type=int, default=max(1, (os.cpu_count() or 2) - 2))
    a = p.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s", stream=sys.stdout)
    try:
        stats = build(aihub74_images=expand_image_args(a.aihub74_images) if a.aihub74_images else [],
                      aihub74_extracted=a.aihub74_extracted, aihub74_train_labels=a.aihub74_train_labels,
                      aihub74_val_labels=a.aihub74_val_labels, aihub74_v3=a.aihub74_v3, aihub74_merges=a.aihub74_merges,
                      aihub71564_dir=a.aihub71564_dir, aihub71564_labels=a.aihub71564_labels, mapping=a.mapping,
                      out=a.out, workers=a.workers, mlflow_uri=os.environ.get("MLFLOW_TRACKING_URI"))
    except BuildError as e:
        log.error("%s", e)
        return 2
    log.info("완료: 이미지 %d, 클래스 %d, 분할 %s, 제외 %s, 오류 %d, %d초", stats["images"], stats["classes"],
             stats["split_counts"], stats["excluded"], stats["error_count"], stats["elapsed_sec"])
    return 0


if __name__ == "__main__":
    sys.exit(main())
