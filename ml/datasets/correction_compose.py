"""승인 수정 쌍 데이터셋 → 재학습 입력과 승인 쌍 평가셋(S15P31E101-760).

입력은 셋이다. 기준 학습 입력(분할 v2 변환 결과), 승인 쌍 데이터셋(`correction_build.py` 출력), 이어 학습할 기준 모델의
`classes.json`이다. 출력 `<out>/`는 학습 스크립트가 고치지 않고 읽는 분할 v2 입력이다.

- `labels.csv`        기준 행을 그대로 앞에 두고, 기준 모델 클래스에 대응된 승인 쌍 train·val 행을 뒤에 더한다
- `classes.json`      기준 학습 입력의 `classes.json` 사본(바이트 같음). 새 클래스는 만들지 않는다
- `stats.json`        기준 `stats.json`에 `correction` 절(버전, 입력 SHA, 분할별 더한 행 수, 사유별 제외 수, 대응표)을 더한다
- `root/`             학습 `image_root`. 기준 사진 폴더와 승인 쌍 폴더를 가리키는 심볼릭 링크다(242 compose 선례)
- `correction-eval/`  승인 쌍 test 행만 담은 평가셋. `eval_classifier.py split --split test`로 바로 평가한다

규칙(결정은 Jira S15P31E101-760, 요지는 `ml/datasets/README.md` "승인 쌍 재학습 입력" 절):

- 회원이 고른 후보의 모델 코드(`model_code` 열)가 기준 모델 클래스에 있으면 그 코드를 먼저 쓴다. 음식 이름은 변형 클래스를 가리지 못한다.
- 그 밖의 행은 음식 이름으로 대응한다. 음식 ID는 환경마다 다르기 때문이다. Spring이 인식 이름을 음식에 잇는 세 단계(같은 이름, 공백 지운 이름,
  사진 라벨 대응표)를 거꾸로 적용한다. 대응 코드가 하나면 그 코드, 없으면 `no_model_class`, 둘 이상이면
  `ambiguous_model_class`로 행을 빼고 센다.
- 같은 입력이면 산출물 바이트가 같다. 실행 시각과 기계 경로는 산출물에 쓰지 않는다(`root/` 링크 대상만 절대 경로다).
- 기준 입력에 test 행이 있거나, `stats.json`에 `split_version`·`freeze_record_sha256`이 없거나, `BUILDING` 표시가 있으면
  거부한다. 입력 오류는 `BuildError`로 멈춘다(종료 코드 2).
- 출력을 쓰는 도중(예: 링크 생성) 실패하면 이번 실행이 만든 출력을 지운다. 그래서 같은 `--out`으로 다시 돌릴 수 있다.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import io
import json
import logging
import os
import re
import sys
from collections import Counter
from collections.abc import Callable
from dataclasses import dataclass
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))  # ml/ — guard 패키지
sys.path.insert(0, str(Path(__file__).resolve().parent))  # ml/datasets — `-m datasets.correction_compose` 실행에서도 찾는다

from aihub74_build import BuildError
from correction_build import SOURCE as CORRECTION_SOURCE

from guard.exit_codes import GuardError
from guard.paths import reject_sealed

LABEL_FOODS = Path(__file__).resolve().parents[2] / "backend" / "src" / "main" / "resources" / "meal" / "photo-label-foods.csv"
LABEL_FOODS_HEADER = "label,source_id,food_name"
CORRECTION_DIR = "correction"  # `root/` 아래 승인 쌍 데이터셋 링크 이름. 승인 쌍 행의 사진 경로 앞부분이다
EVAL_DIR = "correction-eval"
BASE_SPLITS = ("train", "val")
SPLITS = ("train", "val", "test")
EXCLUDE_REASONS = ("no_model_class", "ambiguous_model_class")
# 승인 쌍 행의 모델 코드를 정한 방법. 회원이 고른 후보의 코드(`candidate_code`)를 먼저 쓰고, 없으면 음식 이름으로 대응한다(`food_name`)
LABEL_SOURCES = ("candidate_code", "food_name")
# Java `(?U)\s`(유니코드 White_Space)와 같은 문자 집합. 파이썬 `\s`는 \x1c~\x1f도 지워 Spring과 달라진다.
# 보이지 않는 문자가 편집기에서 바뀌지 않도록 ASCII 밖의 문자는 모두 이스케이프로 쓴다
_WHITE_SPACE = re.compile("[\t\n\x0b\x0c\r \x85\xa0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000]")

log = logging.getLogger("correction_compose")

Link = Callable[[Path, Path], None]


# ----------------------------------------------------------------------------- 대응


def comparison_key(name: str) -> str:
    """Spring `PhotoLabelFoods.comparisonKey`와 같다. 인식 이름의 모든 공백 문자를 지운다."""
    return _WHITE_SPACE.sub("", name)


@dataclass(frozen=True)
class LabelFood:
    label: str
    source_id: str
    food_name: str


def load_label_foods(path: Path) -> list[LabelFood]:
    """Spring `PhotoLabelFoods.read`·`index`와 같은 검사로 대응표를 읽는다. 잘못된 표면 Spring도 기동하지 않는다."""
    lines = path.read_text(encoding="utf-8").splitlines()
    if not lines or lines[0] != LABEL_FOODS_HEADER:
        raise BuildError(f"사진 라벨 대응표의 열 이름이 다르다: {path}")
    entries, keys = [], set()
    for line in lines[1:]:
        cols = line.split(",")
        if '"' in line or len(cols) != 3 or any(not c.strip() for c in cols):
            raise BuildError(f"사진 라벨 대응표 행이 잘못됐다: {line!r}")
        key = comparison_key(cols[0])
        if key in keys:
            raise BuildError(f"사진 라벨 대응표에 라벨이 중복된다: {cols[0]}")
        keys.add(key)
        entries.append(LabelFood(*cols))
    if not entries:
        raise BuildError(f"사진 라벨 대응표가 비었다: {path}")
    return entries


def load_model_classes(path: Path) -> dict[str, str]:
    """기준 모델 클래스 코드 → 이름. run의 목록형(`[{index, code, name}]`)과 데이터셋의 사전형(코드 → {name}) 모두 받는다."""
    doc = json.loads(path.read_text(encoding="utf-8"))
    try:
        if isinstance(doc, dict):
            return {str(code): str(info["name"]) for code, info in doc.items()}
        if isinstance(doc, list):
            out = {str(c["code"]): str(c["name"]) for c in doc}
            if len(out) != len(doc):
                raise BuildError(f"기준 모델 classes.json에 같은 코드가 두 번 있다: {path}")
            return out
    except (KeyError, TypeError) as e:
        raise BuildError(f"기준 모델 classes.json 형식이 다르다({type(e).__name__}: {e}): {path}") from e
    raise BuildError(f"기준 모델 classes.json은 목록이나 사전이다: {path}")


def model_codes_for(food_name: str, model_names: dict[str, str], label_foods: list[LabelFood]) -> list[str]:
    """음식 이름으로 이어지는 기준 모델 클래스 코드(정렬). Spring이 인식 이름 L을 음식 F에 잇는 세 단계를 거꾸로 본다.

    1. L == F (`findByActiveTrueAndNameIn`)
    2. comparisonKey(L) == F에서 일반 공백만 지운 값 (`findActiveByNameWithoutSpacesIn`의 `replace(f.name, ' ', '')`)
    3. 대응표에서 comparisonKey(label) == comparisonKey(L)인 행의 `food_name` == F. Spring은 이 행의 `source_id`로 음식을
       찾는다. 내보내기에는 원본 식품코드가 없어서 `food_name`으로 대신한다. `food_name`이 그 원본 식품코드의 시드 음식
       이름과 같다는 것은 Spring `PhotoLabelFoodsTest`가 CI에서 확인한다. 그래서 `food_name`은 공백을 지우지 않고 그대로 비교한다.

    Spring은 앞 단계에서 다른 음식에 이어진 인식 이름을 뒤 단계로 넘기지 않는다. ml은 음식 목록 전체를 모르므로 이 우선순위는
    보지 않고, 세 단계 중 하나라도 맞는 코드를 모두 모은다.
    """
    food_key = food_name.replace(" ", "")
    by_label = {comparison_key(e.label): e for e in label_foods}
    hits = []
    for code, name in model_names.items():
        key = comparison_key(name)
        entry = by_label.get(key)
        if name == food_name or key == food_key or (entry is not None and entry.food_name == food_name):
            hits.append(code)
    return sorted(hits)


def map_food(food_name: str, model_names: dict[str, str], label_foods: list[LabelFood]) -> tuple[str | None, str | None, list[str]]:
    """(대응 코드, 제외 사유, 후보 코드). 후보가 하나일 때만 대응한다."""
    codes = model_codes_for(food_name, model_names, label_foods)
    if len(codes) == 1:
        return codes[0], None, codes
    return None, ("no_model_class" if not codes else "ambiguous_model_class"), codes


# ----------------------------------------------------------------------------- 입력


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def read_csv(data: bytes) -> tuple[list[str], list[dict]]:
    reader = csv.DictReader(io.StringIO(data.decode("utf-8"), newline=""))
    rows = list(reader)
    return list(reader.fieldnames or []), rows


def read_json(path: Path, what: str) -> object:
    if not path.is_file():
        raise BuildError(f"{what} 파일이 없다: {path}")
    return json.loads(path.read_text(encoding="utf-8"))


@dataclass(frozen=True)
class Base:
    labels: bytes
    fields: list[str]
    rows: list[dict]
    classes: bytes
    stats: dict


def load_base(base_dir: Path) -> Base:
    """기준 학습 입력이 완성된 분할 v2 변환 결과인지 확인한다(`train_classifier.check_v2_dataset`과 같은 조건)."""
    if (base_dir / "BUILDING").exists():
        raise BuildError(f"기준 학습 입력에 BUILDING 표시가 있다(생성이 끝나지 않았다): {base_dir}")
    stats = read_json(base_dir / "stats.json", "기준 stats.json")
    if not isinstance(stats, dict) or not stats.get("split_version") or not stats.get("freeze_record_sha256"):
        raise BuildError(f"기준 학습 입력은 분할 v2 변환 결과여야 한다(stats.json에 split_version·freeze_record_sha256 없음): {base_dir}")
    if "correction" in stats:
        raise BuildError(f"기준 학습 입력이 이미 승인 쌍을 합친 결과다. 합치기 전 입력을 준다: {base_dir}")
    if not (base_dir / "labels.csv").is_file() or not (base_dir / "classes.json").is_file():
        raise BuildError(f"기준 학습 입력에 labels.csv·classes.json이 없다: {base_dir}")
    labels = (base_dir / "labels.csv").read_bytes()
    fields, rows = read_csv(labels)
    missing = sorted({"code", "split", "work_path"} - set(fields))
    if missing:
        raise BuildError(f"기준 labels.csv에 열이 없다: {missing}")
    bad = sorted({r["split"] for r in rows} - set(BASE_SPLITS))
    if bad:
        raise BuildError(f"기준 학습 입력에 train·val이 아닌 행이 있다: {bad}")
    return Base(labels, fields, rows, (base_dir / "classes.json").read_bytes(), stats)


@dataclass(frozen=True)
class Correction:
    labels: bytes
    fields: list[str]
    rows: list[dict]
    names: dict[str, str]  # 승인 쌍 클래스 코드(`food-<ID>`) → 음식 이름
    stats: dict


def load_correction(correction_dir: Path) -> Correction:
    if (correction_dir / "BUILDING").exists():
        raise BuildError(f"승인 쌍 데이터셋에 BUILDING 표시가 있다(빌드가 끝나지 않았다): {correction_dir}")
    stats = read_json(correction_dir / "stats.json", "승인 쌍 stats.json")
    if not isinstance(stats, dict) or stats.get("source") != CORRECTION_SOURCE or not stats.get("dataset_version"):
        raise BuildError(f"승인 쌍 데이터셋(correction_build.py 출력)이 아니다: {correction_dir}")
    classes = read_json(correction_dir / "classes.json", "승인 쌍 classes.json")
    labels = (correction_dir / "labels.csv").read_bytes()
    fields, rows = read_csv(labels)
    unknown = sorted({r["code"] for r in rows} - set(classes))
    if unknown:
        raise BuildError(f"승인 쌍 labels.csv의 코드가 classes.json에 없다: {unknown[:5]}")
    bad = sorted({r["split"] for r in rows} - set(SPLITS))
    if bad:
        raise BuildError(f"승인 쌍 labels.csv의 분할을 모른다: {bad}")
    return Correction(labels, fields, rows, {c: info["name"] for c, info in classes.items()}, stats)


# ----------------------------------------------------------------------------- 합치기


def correction_row(row: dict, model_code: str) -> dict:
    """승인 쌍 행 → 합친 입력의 행. 사진 경로 앞에 `correction/`을 붙여 `root/correction` 링크 아래에서 찾게 한다."""
    return {**row, "code": model_code, "correction_code": row["code"],
            "work_path": f"{CORRECTION_DIR}/{row['work_path']}", "raw_path": f"{CORRECTION_DIR}/{row['raw_path']}"}


def csv_bytes(fields: list[str], rows: list[dict]) -> bytes:
    buf = io.StringIO()
    w = csv.DictWriter(buf, fieldnames=fields, lineterminator="\n", restval="")
    w.writeheader()
    w.writerows(rows)
    return buf.getvalue().encode("utf-8")


def json_bytes(doc) -> bytes:
    return (json.dumps(doc, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")


def base_prefixes(rows: list[dict]) -> list[str]:
    """기준 행 사진 경로의 첫 폴더 이름. `root/` 아래에 같은 이름으로 기준 사진 폴더를 링크한다."""
    prefixes = set()
    for r in rows:
        parts = r["work_path"].split("/")
        if len(parts) < 2 or parts[0] in ("", ".", "..") or ":" in parts[0]:
            raise BuildError(f"기준 행의 work_path가 사진 폴더 아래 상대 경로가 아니다: {r['work_path']}")
        prefixes.add(parts[0])
    if CORRECTION_DIR in prefixes:
        raise BuildError(f"기준 행의 사진 경로가 승인 쌍 링크 이름 {CORRECTION_DIR!r}과 겹친다")
    return sorted(prefixes)


def split_inheritance(corr_stats: dict) -> dict:
    """승인 쌍 데이터셋이 이전 버전의 사진 분할을 이어받았는지(`correction_build.py --inherit-split`).

    `inherited_from_sha256`이 null이면 분할을 새로 정한 버전이다. 첫 버전 뒤에 이렇게 만든 버전은 이전 버전에서 train이던
    사진이 평가셋에 들어갈 수 있다. 여기서는 막지 않고 기록만 한다(규칙은 `ml/datasets/README.md`).
    """
    split = corr_stats.get("split") or {}
    return {k: split.get(k) for k in ("inherited_from_sha256", "inherited_photos", "new_photos")}


def compose_files(base: Base, corr: Correction, model_names: dict[str, str], label_foods: list[LabelFood],
                  input_shas: dict[str, str]) -> dict[str, bytes]:
    """출력 파일 이름(`/` 구분) → bytes. 입력이 같으면 bytes가 같다."""
    base_codes = {r["code"] for r in base.rows}
    if set(model_names) != base_codes:
        only_model, only_base = sorted(set(model_names) - base_codes), sorted(base_codes - set(model_names))
        raise BuildError("기준 모델 클래스와 기준 학습 입력의 코드가 다르다. 이어 학습하면 클래스 순서가 바뀐다"
                         f"(모델에만 {only_model[:5]}, 입력에만 {only_base[:5]})")
    base_exif = base.stats.get("preprocessing", {}).get("exif_transpose", False)
    corr_exif = corr.stats.get("preprocessing", {}).get("exif_transpose", False)
    if base_exif != corr_exif:
        raise BuildError(f"전처리 정책이 다르다(기준 exif_transpose {base_exif}, 승인 쌍 {corr_exif})")

    mapping: dict[str, dict] = {}
    for code in sorted(corr.names):
        model_code, reason, candidates = map_food(corr.names[code], model_names, label_foods)
        mapping[code] = {"name": corr.names[code], "model_code": model_code, "reason": reason, "candidates": candidates}

    added: list[dict] = []
    test_rows: list[dict] = []
    excluded: dict[str, Counter] = {r: Counter() for r in EXCLUDE_REASONS}
    label_source: dict[str, Counter] = {k: Counter() for k in LABEL_SOURCES}
    for row in corr.rows:
        # 회원이 고른 후보의 모델 코드가 기준 모델 클래스에 있으면 그 코드가 정확한 클래스다. 이름 대응은 변형(피자 씬·팬 등)을 가리지 못한다
        candidate = row.get("model_code") or ""
        if candidate in model_names:
            model_code, source = candidate, "candidate_code"
        else:
            m = mapping[row["code"]]
            if m["reason"] is not None:
                excluded[m["reason"]][row["split"]] += 1
                continue
            model_code, source = m["model_code"], "food_name"
        label_source[source][row["split"]] += 1
        out = correction_row(row, model_code)
        (test_rows if row["split"] == "test" else added).append(out)

    extra = [f for f in corr.fields if f not in base.fields] + ["correction_code"]
    labels = csv_bytes(base.fields + extra, base.rows + added)
    excluded_rows = {r: {s: excluded[r][s] for s in SPLITS} for r in EXCLUDE_REASONS}
    for m in mapping.values():
        m["rows"] = {s: 0 for s in SPLITS}
    for row in corr.rows:
        mapping[row["code"]]["rows"][row["split"]] += 1
    summary = {"classes": len(mapping), "mapped": sum(m["reason"] is None for m in mapping.values()),
               **{r: sum(m["reason"] == r for m in mapping.values()) for r in EXCLUDE_REASONS}}
    split = split_inheritance(corr.stats)
    section = {
        "dataset_version": corr.stats["dataset_version"],
        "input_sha256": corr.stats.get("input_sha256"),
        "correction_split": split,
        "inputs": input_shas,
        "rows_added": {s: sum(1 for r in added if r["split"] == s) for s in BASE_SPLITS},
        "eval_rows": len(test_rows),
        "excluded_rows": excluded_rows,
        "label_source": {k: {s: label_source[k][s] for s in SPLITS} for k in LABEL_SOURCES},
        "mapping_summary": summary,
        "mapping": mapping,
        "image_path_prefix": f"{CORRECTION_DIR}/",  # 승인 쌍 행의 work_path 앞부분. 학습 image_root는 `root/`다
    }
    stats = dict(base.stats)
    stats["dataset_version"] = f"{base.stats.get('dataset_version')}+{corr.stats['dataset_version']}"
    stats["correction"] = section

    eval_stats = {
        "dataset_version": corr.stats["dataset_version"],
        "source": CORRECTION_SOURCE,
        "input_sha256": corr.stats.get("input_sha256"),
        "correction_split": split,
        "split": "test",
        "rows": len(test_rows),
        "per_class": dict(sorted(Counter(r["code"] for r in test_rows).items())),
        "excluded_rows": {r: excluded_rows[r]["test"] for r in EXCLUDE_REASONS},
        "inputs": input_shas,
        "mapping_summary": summary,
        "preprocessing": corr.stats.get("preprocessing", {}),
    }
    return {
        "labels.csv": labels,
        "classes.json": base.classes,
        "stats.json": json_bytes(stats),
        f"{EVAL_DIR}/labels.csv": csv_bytes(corr.fields + ["correction_code"], test_rows),
        f"{EVAL_DIR}/classes.json": base.classes,
        f"{EVAL_DIR}/stats.json": json_bytes(eval_stats),
    }


def symlink_dir(target: Path, link: Path) -> None:
    os.symlink(target, link, target_is_directory=True)


def remove_outputs(out: Path, *, remove_self: bool) -> None:
    """실패한 실행의 출력을 지운다. 링크는 따라 들어가지 않고 링크 자체만 지운다(기준·승인 쌍 사진은 그대로 둔다)."""
    for p in out.iterdir():
        if p.is_symlink():
            p.unlink()
        elif p.is_dir():
            remove_outputs(p, remove_self=True)
        else:
            p.unlink()
    if remove_self:
        out.rmdir()


def compose(*, base_dir: Path, correction_dir: Path, classes: Path, out: Path, label_foods: Path = LABEL_FOODS,
            base_image_root: Path | None = None, link: Link = symlink_dir) -> dict:
    """합친 학습 입력과 평가셋을 쓰고 `stats.json`의 `correction` 절을 돌려준다.

    `root/<기준 사진 폴더>`는 기준 사진 루트(`base_image_root`, 없으면 `base_dir`)의 같은 이름 폴더를, `root/correction`과
    `correction-eval/correction`은 승인 쌍 데이터셋 폴더를 가리킨다. 사진은 복사하지 않는다.
    """
    image_root = base_image_root or base_dir
    try:
        reject_sealed(base_dir, correction_dir, classes, out, label_foods, image_root)
    except GuardError as e:
        raise BuildError(str(e)) from e
    if out.exists() and any(out.iterdir()):
        raise BuildError(f"출력 경로가 비어 있지 않다. 새 경로를 쓴다: {out}")
    base = load_base(base_dir)
    corr = load_correction(correction_dir)
    model_names = load_model_classes(classes)
    foods = load_label_foods(label_foods)
    prefixes = base_prefixes(base.rows)
    missing = [p for p in prefixes if not (image_root / p).is_dir()]
    if missing:
        raise BuildError(f"기준 사진 루트에 폴더가 없다: {image_root} {missing}")
    input_shas = {"base_labels_csv": sha256_bytes(base.labels), "correction_labels_csv": sha256_bytes(corr.labels),
                  "model_classes_json": sha256_bytes(classes.read_bytes()),
                  "label_foods_csv": sha256_bytes(label_foods.read_bytes())}
    files = compose_files(base, corr, model_names, foods, input_shas)

    out_created = not out.exists()
    out.mkdir(parents=True, exist_ok=True)
    try:
        (out / "BUILDING").write_text("incomplete until BUILDING is removed", encoding="utf-8")
        for name, data in files.items():
            path = out / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
        try:
            (out / "root").mkdir()
            for p in prefixes:
                link((image_root / p).resolve(), out / "root" / p)
            link(correction_dir.resolve(), out / "root" / CORRECTION_DIR)
            link(correction_dir.resolve(), out / EVAL_DIR / CORRECTION_DIR)
        except OSError as e:
            raise BuildError(f"사진 루트 링크를 만들지 못했다({type(e).__name__}: {e}). 심볼릭 링크를 만들 수 있는 환경에서 돌린다") from e
    except BaseException:
        # 위에서 출력 경로가 없거나 비어 있음을 확인했으므로 안의 것은 모두 이번 실행이 만들었다. 지워서 같은 --out으로 다시 돌린다
        remove_outputs(out, remove_self=out_created)
        raise
    (out / "BUILDING").unlink()
    return json.loads(files["stats.json"])["correction"]


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--base", required=True, type=Path, help="기준 학습 입력(분할 v2 변환 결과). train·val 행만 있어야 한다")
    p.add_argument("--base-image-root", type=Path,
                   help="기준 학습의 image_root(union 빌드 폴더나 242 compose의 root/). 없으면 --base")
    p.add_argument("--correction", required=True, type=Path, help="승인 쌍 데이터셋 버전 폴더(correction_build.py 출력)")
    p.add_argument("--classes", required=True, type=Path, help="이어 학습할 기준 모델의 classes.json(run 목록형 또는 데이터셋 사전형)")
    p.add_argument("--label-foods", type=Path, default=LABEL_FOODS, help="사진 라벨 대응표(기본: backend 리소스)")
    p.add_argument("--out", required=True, type=Path, help="출력 폴더. 없거나 비어 있어야 한다")
    a = p.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s", stream=sys.stdout)
    try:
        section = compose(base_dir=a.base, correction_dir=a.correction, classes=a.classes, out=a.out,
                          label_foods=a.label_foods, base_image_root=a.base_image_root)
    except BuildError as e:
        log.error("%s", e)
        return 2
    log.info("완료: 더한 행 %s, 평가셋 %d행, 클래스 대응 %s, 제외 %s", section["rows_added"], section["eval_rows"],
             section["mapping_summary"], section["excluded_rows"])
    log.info("학습: --set dataset_dir=%s image_root=%s \"dataset_labels_sha256='%s'\"", a.out, a.out / "root",
             sha256_bytes((a.out / "labels.csv").read_bytes()))
    return 0


if __name__ == "__main__":
    sys.exit(main())
