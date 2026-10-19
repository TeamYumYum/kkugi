"""이미 빌드한 AI Hub 74번 데이터셋에서 다음 버전을 파생한다. 같은 음식 클래스를 합치고 퇴화 상자를 비운다.

원본 zip을 다시 풀거나 작업본을 다시 만들지 않는다. `<base>`의 `labels.csv`·`classes.json`·`split.json`을 읽어
`<out_root>/<version>/`에 같은 형식의 파일을 쓰고, 이미지 경로는 새 디렉터리 기준 상대 경로로 `<base>`의 파일을 가리킨다.

- 병합표(`aihub74_merges.csv`, 열 `code,into,reason`): `code` 클래스의 사진을 `into` 클래스로 옮긴다. 합친 클래스의
  이름·1인분 중량·영양은 `into` 값을 그대로 쓰고 `merged_from`에 합쳐진 코드를 남긴다.
- 분할은 `<base>/split.json`을 그대로 이어받는다. 세트 id가 같으므로 base와 test 사진이 같다.
- 근거: `plans/S15P31E101-92.md` 2장.
"""

from __future__ import annotations

import argparse
import csv
import json
import logging
import os
import shutil
import sys
import time
from collections import Counter, defaultdict
from pathlib import Path

from aihub74_build import LABEL_FIELDS, MIN_TEST_PER_CLASS, Box, BuildError, _log_to_mlflow, clean_box

DEFAULT_MERGES = Path(__file__).with_name("aihub74_merges.csv")

log = logging.getLogger("aihub74_derive")


def load_merges(path: Path) -> dict[str, str]:
    """병합표를 읽어 code → into 매핑을 돌려준다. 자기 자신, 중복, 연쇄(into가 다시 합쳐지는 코드)는 거부한다."""
    merges: dict[str, str] = {}
    with open(path, encoding="utf-8", newline="") as f:
        for r in csv.DictReader(f):
            code, into = r["code"].strip(), r["into"].strip()
            if code == into:
                raise BuildError(f"병합표: {code}가 자기 자신으로 합쳐진다")
            if code in merges:
                raise BuildError(f"병합표: {code}가 두 번 나온다")
            merges[code] = into
    chained = sorted(c for c, into in merges.items() if into in merges)
    if chained:
        raise BuildError(f"병합표: 대표 코드가 다시 합쳐진다(연쇄) {chained}")
    return merges


def merge_classes(classes: dict[str, dict], merges: dict[str, str]) -> dict[str, dict]:
    unknown = sorted({c for pair in merges.items() for c in pair} - set(classes))
    if unknown:
        raise BuildError(f"병합표의 코드 {len(unknown)}개가 base classes.json에 없다: {unknown}")
    merged_from: dict[str, list[str]] = defaultdict(list)
    for code, into in sorted(merges.items()):
        merged_from[into].append(code)
    out: dict[str, dict] = {}
    for code, entry in classes.items():
        if code in merges:
            continue
        out[code] = {**entry, "merged_from": merged_from[code]} if code in merged_from else entry
    return out


def _box(row: dict, prefix: str) -> Box | None:
    vals = [row[f"{prefix}_{k}"] for k in ("xmin", "ymin", "xmax", "ymax")]
    return Box(*(int(v) for v in vals)) if all(v != "" for v in vals) else None


def derive(base: Path, merges_path: Path, out_root: Path, version: str, *, mlflow_uri: str | None) -> dict:
    t0 = time.time()
    out = out_root / version
    if out.resolve() == base.resolve():
        raise BuildError("출력 디렉터리가 base와 같다")
    out.mkdir(parents=True, exist_ok=True)
    base_stats = json.loads((base / "stats.json").read_text(encoding="utf-8"))
    classes = json.loads((base / "classes.json").read_text(encoding="utf-8"))
    split_map = json.loads((base / "split.json").read_text(encoding="utf-8"))
    merges = load_merges(merges_path)
    new_classes = merge_classes(classes, merges)

    per_class: dict[str, Counter] = defaultdict(Counter)
    moved: Counter = Counter()
    degenerate: Counter = Counter()
    rows = []
    with open(base / "labels.csv", encoding="utf-8", newline="") as f:
        for r in csv.DictReader(f):
            if split_map.get(r["set_id"]) != r["split"]:
                raise BuildError(f"base labels.csv와 split.json이 다르다: {r['stem']}")
            if r["code"] in merges:
                moved[r["code"]] += 1
                r["code"] = merges[r["code"]]
            for kind in ("dish", "food"):
                box = _box(r, kind)
                if box is not None and clean_box(box) is None:
                    degenerate[kind] += 1
                    for k in ("xmin", "ymin", "xmax", "ymax"):
                        r[f"{kind}_{k}"] = ""
            for key in ("raw_path", "work_path"):
                r[key] = os.path.relpath(base / r[key], out)
            per_class[r["code"]][r["split"]] += 1
            rows.append(r)
    with open(out / "labels.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=LABEL_FIELDS)
        w.writeheader()
        w.writerows(rows)
    shutil.copyfile(base / "split.json", out / "split.json")
    (out / "classes.json").write_text(json.dumps(new_classes, ensure_ascii=False, indent=1), encoding="utf-8")

    codes = sorted(new_classes)
    stats = {
        "dataset_version": version,
        "base_version": base_stats.get("dataset_version"),
        "images": len(rows), "classes": len(codes),
        "merges": [{"code": c, "into": into, "name": classes[c]["name"], "into_name": classes[into]["name"],
                    "images": moved[c]} for c, into in sorted(merges.items())],
        "split_counts": dict(Counter(r["split"] for r in rows)),
        "per_class": {c: dict(per_class[c]) for c in codes},
        "classes_with_test_below_min": sorted(c for c in codes if per_class[c]["test"] < MIN_TEST_PER_CLASS),
        "no_food_box": sum(1 for r in rows if r["food_xmin"] == ""),
        "multi_food": sum(int(r["multi_food"]) for r in rows),
        "degenerate_boxes": {"food": degenerate["food"], "dish": degenerate["dish"]},
        "elapsed_sec": round(time.time() - t0),
    }
    (out / "stats.json").write_text(json.dumps(stats, ensure_ascii=False, indent=1), encoding="utf-8")
    if mlflow_uri:
        try:
            _log_to_mlflow(mlflow_uri, out, stats, source=f"derived from {stats['base_version']}")
        except Exception as e:  # noqa: BLE001 - 서버가 죽어 있어도 빌드 결과는 유효하다
            log.warning("MLflow 기록 실패(%s): %s", mlflow_uri, e)
    else:
        log.info("MLFLOW_TRACKING_URI 없음: MLflow 기록 건너뜀")
    return stats


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--base", required=True, type=Path, help="이미 빌드한 데이터셋 디렉터리(예: C:/aihub/datasets/aihub74-val-v1)")
    p.add_argument("--merges", type=Path, default=DEFAULT_MERGES, help="병합표 csv(기본: 이 스크립트 옆 aihub74_merges.csv)")
    p.add_argument("--version", required=True, help="새 버전 이름(예: aihub74-val-v2)")
    p.add_argument("--out", type=Path, help="출력 루트. 기본은 base의 상위 디렉터리")
    a = p.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s", stream=sys.stdout)
    try:
        stats = derive(a.base, a.merges, a.out or a.base.parent, a.version, mlflow_uri=os.environ.get("MLFLOW_TRACKING_URI"))
    except BuildError as e:
        log.error("%s", e)
        return 2
    log.info("완료: %s ← %s, 이미지 %d, 클래스 %d, 병합 %s, 퇴화 상자 %s", stats["dataset_version"], stats["base_version"],
             stats["images"], stats["classes"], [(m["name"], m["into_name"], m["images"]) for m in stats["merges"]],
             stats["degenerate_boxes"])
    return 0


if __name__ == "__main__":
    sys.exit(main())
