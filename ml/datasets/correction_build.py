"""관리자가 승인한 예측·수정 쌍 → 학습용 데이터셋 빌드(S15P31E101-744).

입력은 `GET /api/v1/admin/correction-pairs/approved` 응답을 저장한 JSON 파일이다(봉투 전체 또는 `data`만).
출력 `<out>/<version>/`에 AI Hub 빌드와 같은 형식을 만든다. 학습 스크립트는 고치지 않고 읽는다.

- `raw/<사진 인식 ID>.jpg`     내려받은 원본. 있으면 다시 받지 않는다(사진 주소는 10분 뒤 만료된다)
- `work1024/<사진 인식 ID>.jpg` EXIF 방향을 적용한 긴 변 1024px 작업본
- `labels.csv`                 라벨이 붙은 영역 1개당 한 줄. 74 열 + `source, region_no, corrected, deleted`
- `split.json`                 사진 인식 ID → 분할
- `classes.json`               `food-<음식 목록 ID>` → 이름, 음식 목록 ID
- `stats.json`                 쌍·행 수, 수정·비수정 수, 클래스별 분할 수, 기간, 사유별 제외 수, 입력 SHA-256

규칙(결정은 Jira S15P31E101-744, 요지는 `ml/datasets/README.md` "승인 수정 쌍 빌드" 절):

- 라벨은 영역 번호(`candidateRegionNo`)가 같은 지금 항목의 음식이다. 수정하지 않은 쌍과 지운 식사의 쌍도 넣는다.
- 목록 밖 음식, 회원의 개인 음식, 항목이 없거나 둘 이상인 영역, 후보에 없던 추가 항목,
  여러 영역 사진의 퇴화 상자는 행을 만들지 않고 사유별로 센다.
- 분할 단위는 사진이다. 사진의 층화 클래스는 영역 번호가 가장 작은 행의 클래스다.
- 같은 승인 쌍이면 산출물 바이트가 같다. 사진 주소와 실행 시각은 산출물에 쓰지 않는다.
- 입력 형식 오류, 사진 내려받기 실패, 같은 버전의 다른 입력은 `BuildError`로 멈춘다(종료 코드 2).
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import io
import json
import logging
import math
import os
import sys
import urllib.request
from collections import Counter, defaultdict
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Callable

from aihub74_build import (JPEG_QUALITY, LABEL_FIELDS, MIN_BOX_PX, SPLIT_BOUNDS, WORK_LONG_SIDE, Box, BuildError,
                           assign_splits, clean_box, hash_key)

SOURCE = "correction-pairs-approved"
CORRECTION_FIELDS = LABEL_FIELDS + ["source", "region_no", "corrected", "deleted", "model_code"]
SPLITS = ("train", "val", "test")
OUT_ENTRIES = {"raw", "work1024", "BUILDING", "labels.csv", "classes.json", "split.json", "stats.json"}
DOWNLOAD_TIMEOUT_SEC = 30
# 제외 사유. 단위는 사유마다 다르다(README "제외 사유" 표)
EXCLUDE_REASONS = (
    "unlisted_food",      # 영역의 항목이 음식 목록 밖(foodId 없음). 영역 단위
    "personal_food",      # 영역의 항목이 회원의 개인 음식(personalFood). 영역 단위
    "region_removed",     # 영역에서 온 항목이 없다(회원이 뺌). 영역 단위
    "region_ambiguous",   # 영역에서 온 항목이 둘 이상. 영역 단위
    "unknown_region",     # 항목이 가리키는 영역 번호가 쌍의 영역 목록에 없다. 항목 단위
    "added_item",         # 후보에 없던 추가 항목(상자 없음). 항목 단위
    "degenerate_box",     # 영역이 둘 이상인 사진에서 상자가 `MIN_BOX_PX` 미만. 영역 단위
    "no_photo",           # 사진 주소가 없고 내려받은 원본도 없다. 쌍 단위
    "photo_error",        # 받은 사진의 디코딩·EXIF 적용 실패. 쌍 단위(내려받기 실패는 빌드를 멈춘다)
)

log = logging.getLogger("correction_build")

Fetch = Callable[[str], bytes]


# ----------------------------------------------------------------------------- 입력


@dataclass(frozen=True)
class Region:
    region_no: int
    box: tuple[float, float, float, float] | None  # 정방향 사진 기준 0~1 (x, y, 너비, 높이). None이면 사진 전체


@dataclass(frozen=True)
class Item:
    food_name: str
    food_id: int | None
    region_no: int | None
    personal_food: bool = False  # 회원의 개인 음식. foodId가 있어도 라벨로 쓰지 않는다
    rank: int | None = None  # 이 항목이 온 후보의 영역 안 순위


@dataclass(frozen=True)
class Candidate:
    region_no: int
    rank: int
    food_name: str
    food_id: int | None
    model_code: str | None  # 모델이 예측한 클래스 코드. 이전 응답에는 없다


@dataclass(frozen=True)
class Pair:
    pid: int
    approved_at: str  # 입력 문자열 그대로. 오프셋이 있는 ISO 시각인지는 `parse_pair`가 확인한다
    eaten_at: str
    corrected: bool
    deleted: bool
    model: str
    photo_url: str | None
    regions: tuple[Region, ...]
    items: tuple[Item, ...]
    candidates: tuple[Candidate, ...] = ()


def load_export(path: Path) -> list[dict]:
    """응답 봉투(`{"success", "data": {"items"}}`) 또는 `data`(`{"items"}`)를 받아 항목 목록을 돌려준다."""
    body = json.loads(path.read_text(encoding="utf-8"))
    if isinstance(body, dict) and isinstance(body.get("data"), dict):
        body = body["data"]
    if not isinstance(body, dict) or not isinstance(body.get("items"), list):
        raise BuildError(f"내보내기 파일에 items 목록이 없다: {path}")
    return body["items"]


def _parse_instant(value: object) -> str:
    """오프셋이 있는 ISO 시각인지 확인하고 입력 문자열을 그대로 돌려준다. 오프셋이 없으면 다른 값과 비교할 수 없다."""
    text = str(value)
    if datetime.fromisoformat(text).tzinfo is None:
        raise ValueError(f"시각에 오프셋이 없다: {text}")
    return text


def _parse_box(box: dict) -> tuple[float, float, float, float]:
    values = tuple(float(box[k]) for k in ("x", "y", "width", "height"))
    if not all(math.isfinite(v) and 0 <= v <= 1 for v in values):
        raise ValueError(f"상자 값은 0~1 유한수다: {values}")
    return values


def _parse_personal(value: object) -> bool:
    """`personalFood`가 없으면(이전 응답) 공용 음식으로 본다. 문자열 "false"가 참이 되지 않게 bool만 받는다."""
    if value is None:
        return False
    if not isinstance(value, bool):
        raise ValueError(f"personalFood는 true·false다: {value!r}")
    return value


def parse_pair(raw: dict) -> Pair:
    """항목 하나를 해석한다. 시각·상자 형식 오류도 여기서 `BuildError`로 바꿔, 사진을 받거나 출력을 지우기 전에 멈춘다."""
    try:
        pair = raw["pair"]
        regions = []
        for r in raw["regions"]:
            box = r.get("box")
            regions.append(Region(int(r["regionNo"]), None if box is None else _parse_box(box)))
        items = tuple(Item(str(it["foodName"]), None if it.get("foodId") is None else int(it["foodId"]),
                           None if it.get("candidateRegionNo") is None else int(it["candidateRegionNo"]),
                           _parse_personal(it.get("personalFood")),
                           None if it.get("candidateRank") is None else int(it["candidateRank"]))
                      for it in pair["items"])
        candidates = tuple(Candidate(int(c["regionNo"]), int(c["rank"]), str(c["foodName"]),
                                     None if c.get("foodId") is None else int(c["foodId"]),
                                     None if c.get("modelFoodCode") is None else str(c["modelFoodCode"]))
                           for c in pair.get("candidates", []))
        model = pair.get("model") or {}
        return Pair(int(pair["photoRecognitionId"]), _parse_instant(raw["approvedAt"]), _parse_instant(pair["eatenAt"]),
                    bool(pair["corrected"]), bool(pair.get("deleted", False)),
                    f"{model.get('name')}:{model.get('version')}", pair.get("photoUrl"),
                    tuple(sorted(regions, key=lambda r: r.region_no)), items, candidates)
    except (KeyError, TypeError, ValueError) as e:
        raise BuildError(f"내보내기 항목 형식이 다르다({type(e).__name__}: {e}): {str(raw)[:200]}") from e


def input_sha256(items: list[dict]) -> str:
    """사진 주소를 뺀 항목을 사진 인식 ID 순, 키 정렬 JSON으로 만들어 해시한다. 주소 서명이 바뀌어도 같은 값이다."""
    stripped = []
    for raw in items:
        raw = json.loads(json.dumps(raw))
        raw.get("pair", {}).pop("photoUrl", None)
        stripped.append(raw)
    stripped.sort(key=lambda r: int(r["pair"]["photoRecognitionId"]))
    text = json.dumps(stripped, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


@dataclass(frozen=True)
class LabeledRegion:
    region: Region
    food_id: int
    food_name: str
    model_code: str | None = None  # 회원이 고른 후보의 모델 코드. 음식이 그 후보와 같을 때만 있다


def candidate_code(pair: Pair, item: Item) -> str | None:
    """항목이 온 후보(영역 번호, 순위)의 모델 코드. 회원이 검색으로 음식을 바꿔도 영역 번호가 남으므로, 후보의 음식이 항목과 같을 때만 준다.

    음식 이름만으로는 변형(피자 씬·팬 등)을 가릴 수 없다. 모델이 낸 후보를 회원이 골랐으면 그 코드가 정확한 클래스다(S15P31E101-744).
    """
    if item.rank is None or item.food_id is None:
        return None
    for c in pair.candidates:
        if c.region_no == item.region_no and c.rank == item.rank:
            return c.model_code if c.food_id == item.food_id else None
    return None


def label_regions(pair: Pair, excluded: Counter) -> list[LabeledRegion]:
    """영역마다 지금 항목 하나를 라벨로 붙인다. 붙지 않은 영역과 상자 없는 항목은 사유별로 센다."""
    region_nos = {r.region_no for r in pair.regions}
    by_region: dict[int, list[Item]] = defaultdict(list)
    for it in pair.items:
        if it.region_no is None:
            excluded["added_item"] += 1
        elif it.region_no not in region_nos:
            excluded["unknown_region"] += 1
        else:
            by_region[it.region_no].append(it)
    labeled = []
    for region in pair.regions:
        found = by_region.get(region.region_no, [])
        if not found:
            excluded["region_removed"] += 1
        elif len(found) > 1:
            excluded["region_ambiguous"] += 1
        elif found[0].food_id is None:
            excluded["unlisted_food"] += 1
        elif found[0].personal_food:
            excluded["personal_food"] += 1  # 회원마다 다른 개인 음식이 클래스가 되지 않게 한다
        else:
            labeled.append(LabeledRegion(region, found[0].food_id, found[0].food_name,
                                         candidate_code(pair, found[0])))
    return labeled


# ----------------------------------------------------------------------------- 사진


def download(url: str) -> bytes:
    with urllib.request.urlopen(url, timeout=DOWNLOAD_TIMEOUT_SEC) as res:  # noqa: S310 - 관리자가 받은 사진 주소
        return res.read()


def _write_atomic(path: Path, data: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + ".part")
    tmp.write_bytes(data)
    os.replace(tmp, path)  # 중단되어도 잘린 파일이 최종 이름으로 남지 않는다


def _decode_check(data: bytes) -> None:
    from PIL import Image

    with Image.open(io.BytesIO(data)) as im:
        im.load()


def ensure_raw(pair: Pair, raw_path: Path, fetch: Fetch) -> str | None:
    """원본을 준비한다. 이미 있으면 받지 않는다. 제외 사유(`no_photo`·`photo_error`)를 돌려주고, 성공하면 None.

    내려받기 실패는 `BuildError`로 멈춘다. 받은 시점에 따라 산출물이 달라지면 같은 승인 쌍이 같은 데이터셋이 아니게 된다.
    이미 받은 원본은 `raw/`에 남으므로, 다시 내보내 같은 버전으로 돌리면 남은 사진만 받는다.
    """
    if raw_path.exists():
        return None
    if not pair.photo_url:
        return "no_photo"
    try:
        data = fetch(pair.photo_url)
    except Exception as e:  # noqa: BLE001 - 네트워크·만료 주소 등 원인과 무관하게 같은 복구 절차다
        # 메시지에 주소가 섞일 수 있어 예외 종류만 쓴다
        raise BuildError(f"사진 {pair.pid} 내려받기 실패({type(e).__name__}). 주소가 만료됐을 수 있다. "
                         "승인 쌍을 다시 내보내 같은 --version으로 다시 실행한다(받은 원본은 raw/에 남아 다시 받지 않는다)") from None
    try:
        _decode_check(data)  # 깨진 파일을 원본으로 남기면 다음 실행도 실패하므로 확인한 뒤 쓴다
    except Exception as e:  # noqa: BLE001 - 받았지만 사진이 아닌 파일은 한 장만 뺀다
        log.warning("사진 %d 디코딩 실패: %s", pair.pid, type(e).__name__)
        return "photo_error"
    _write_atomic(raw_path, data)
    return None


def make_work(raw_path: Path, work_path: Path) -> tuple[tuple[int, int], tuple[int, int]]:
    """원본 → EXIF 정방향 작업본. 돌려주는 값: (저장된 원본 크기, 작업본 크기). 원본 크기는 통합 빌드처럼 EXIF 적용 전이다."""
    from PIL import Image, ImageOps

    with Image.open(raw_path) as raw:
        raw_size = raw.size
        im = ImageOps.exif_transpose(raw).convert("RGB")
    im.thumbnail((WORK_LONG_SIDE, WORK_LONG_SIDE), Image.Resampling.LANCZOS)
    buf = io.BytesIO()
    im.save(buf, "JPEG", quality=JPEG_QUALITY, optimize=True)
    _write_atomic(work_path, buf.getvalue())
    return raw_size, im.size


def work_box(region: Region, work: tuple[int, int]) -> Box | None:
    """0~1 상자 → 작업본 픽셀 상자. 사진 전체 영역이거나 `MIN_BOX_PX` 미만이면 None."""
    if region.box is None:
        return None
    ww, wh = work
    x, y, w, h = region.box
    values = (round(x * ww), round(y * wh), round((x + w) * ww), round((y + h) * wh))
    return clean_box(Box(*(max(0, min(v, bound)) for v, bound in zip(values, (ww, wh, ww, wh)))))


# ----------------------------------------------------------------------------- 분할


def load_previous_split(path: Path) -> dict[str, str]:
    previous = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(previous, dict) or any(v not in SPLITS for v in previous.values()):
        raise BuildError(f"이전 split.json 형식이 다르다(값은 train·val·test): {path}")
    return {str(k): v for k, v in previous.items()}


SPLIT_PCT = (SPLIT_BOUNDS[0], SPLIT_BOUNDS[1] - SPLIT_BOUNDS[0], 100 - SPLIT_BOUNDS[1])  # train, val, test = 80, 10, 10


def split_photos(strata: dict[str, str], previous: dict[str, str] | None) -> dict[str, str]:
    """사진을 층화 클래스별 80/10/10으로 나눈다.

    이어받지 않으면(`previous` None) 통합 빌드와 같은 `assign_splits`다. 이어받으면 이전 사진의 분할은 그대로 두고,
    새 사진을 클래스마다 해시 순으로 한 장씩 배정한다. 각 사진은 그 사진까지 센 클래스 사진 수의 목표(80/10/10)에
    가장 모자란 분할로 간다. 동률이면 train, val, test 순이다. 새 사진만 잘라 배정하면 버전마다 클래스당 1~2장씩
    들어올 때 val·test가 영영 비기 때문이다. 이전 사진은 이번 내보내기에 있는 것만 센다.
    """
    if previous is None:
        by_class: dict[str, set[str]] = defaultdict(set)
        for sid, cls in strata.items():
            by_class[cls].add(sid)
        return assign_splits(by_class)
    split_map = {sid: previous[sid] for sid in strata if sid in previous}
    counts: dict[str, Counter] = defaultdict(Counter)
    new_by_class: dict[str, list[str]] = defaultdict(list)
    for sid, cls in strata.items():
        if sid in previous:
            counts[cls][previous[sid]] += 1
        else:
            new_by_class[cls].append(sid)
    for cls in sorted(new_by_class):
        count = counts[cls]
        for sid in sorted(new_by_class[cls], key=hash_key):
            n = sum(count.values()) + 1
            # 모자람 = 목표 - 현재. 소수 오차가 없게 100배 정수로 비교한다. max는 동률이면 앞(train)을 고른다
            split = max(SPLITS, key=lambda s: n * SPLIT_PCT[SPLITS.index(s)] - 100 * count[s])
            count[split] += 1
            split_map[sid] = split
    return split_map


# ----------------------------------------------------------------------------- 빌드


def _instant(text: str) -> datetime:
    return datetime.fromisoformat(text)


def _period(values: list[str]) -> dict[str, str | None]:
    if not values:
        return {"min": None, "max": None}
    ordered = sorted(values, key=lambda v: (_instant(v), v))
    return {"min": ordered[0], "max": ordered[-1]}


def _pick_name(names: Counter) -> str:
    """이름이 쌍마다 다르면 가장 많은 이름, 동률이면 가나다순 첫 이름."""
    return min(names.items(), key=lambda kv: (-kv[1], kv[0]))[0]


def _write_json(path: Path, obj: object) -> None:
    _write_atomic(path, (json.dumps(obj, ensure_ascii=False, indent=1) + "\n").encode("utf-8"))


def prepare_out(out: Path, sha: str) -> None:
    """새 디렉터리를 만들거나, 같은 입력으로 만든 이 빌더의 버전 디렉터리를 다시 쓴다. `raw/`의 원본은 그대로 재사용한다.

    이 빌더가 쓰지 않는 파일이 있거나, 다른 빌더의 `stats.json`이나 다른 입력(`input_sha256`)의 `stats.json`이 있으면
    거부한다. 한 버전 이름은 한 입력만 가리켜야 MLflow의 `dataset_version`이 식별자 구실을 한다.
    """
    unknown = sorted(p.name for p in out.iterdir() if p.name not in OUT_ENTRIES) if out.exists() else []
    if unknown:
        raise BuildError(f"출력 경로에 이 빌더가 쓰지 않는 파일이 있다. 새 경로를 쓴다: {out} {unknown[:5]}")
    stats_path = out / "stats.json"
    if stats_path.exists():
        try:
            existing = json.loads(stats_path.read_text(encoding="utf-8"))
            source, existing_sha = existing.get("source"), existing.get("input_sha256")
        except (ValueError, AttributeError):
            source = existing_sha = None
        if source != SOURCE:
            raise BuildError(f"다른 빌더의 데이터셋이다. 덮어쓰지 않는다: {out}")
        if existing_sha != sha:
            raise BuildError(f"이 버전은 다른 내보내기로 만들었다(input_sha256이 다르다). 새 --version 이름을 쓴다: {out}")
        stats_path.unlink()  # 끝까지 돌기 전에는 완성본으로 보이지 않게 한다
    out.mkdir(parents=True, exist_ok=True)
    (out / "BUILDING").write_text("incomplete until stats.json exists", encoding="utf-8")


def build(*, export: Path, version: str, out_root: Path, inherit_split: Path | None = None,
          fetch: Fetch = download, mlflow_uri: str | None = None) -> dict:
    raw_items = load_export(export)
    pairs = sorted((parse_pair(r) for r in raw_items), key=lambda p: p.pid)
    dup = sorted(pid for pid, n in Counter(p.pid for p in pairs).items() if n > 1)
    if dup:
        raise BuildError(f"같은 사진 인식 ID가 두 번 있다: {dup[:10]}")
    previous = load_previous_split(inherit_split) if inherit_split else None
    sha = input_sha256(raw_items)

    out = out_root / version
    prepare_out(out, sha)
    excluded: Counter = Counter({r: 0 for r in EXCLUDE_REASONS})
    excluded_ids: dict[str, list[int]] = defaultdict(list)
    names: dict[int, Counter] = defaultdict(Counter)
    rows: list[dict] = []
    included: list[Pair] = []
    boxes: Counter = Counter({"whole_photo": 0, "degenerate": 0})

    def exclude(reason: str, pid: int) -> None:
        excluded[reason] += 1
        excluded_ids[reason].append(pid)

    for pair in pairs:
        before = Counter(excluded)
        labeled = label_regions(pair, excluded)
        for reason in EXCLUDE_REASONS:
            if excluded[reason] > before[reason]:
                excluded_ids[reason].append(pair.pid)
        if not labeled:
            continue
        raw_path, work_path = out / "raw" / f"{pair.pid}.jpg", out / "work1024" / f"{pair.pid}.jpg"
        reason = ensure_raw(pair, raw_path, fetch)
        if reason is None:
            try:
                raw_size, work = make_work(raw_path, work_path)
            except Exception as e:  # noqa: BLE001 - EXIF 오류·손상 원본도 한 장만 뺀다
                log.warning("사진 %d 작업본 실패: %s", pair.pid, type(e).__name__)
                reason = "photo_error"
        if reason is not None:
            exclude(reason, pair.pid)
            continue
        multi_region = len(pair.regions) > 1
        # 추가 항목이 있으면 사진에 라벨 밖 음식이 함께 있다
        multi_food = int(multi_region or any(it.region_no is None for it in pair.items))
        pair_rows = []
        for lr in labeled:
            box = work_box(lr.region, work)
            if lr.region.box is None:
                boxes["whole_photo"] += 1
            elif box is None:
                if multi_region:
                    # 상자를 비우면 학습이 사진 전체를 이 음식으로 자른다. 다른 음식이 함께 찍힌 사진이므로 뺀다
                    exclude("degenerate_box", pair.pid)
                    continue
                boxes["degenerate"] += 1
            names[lr.food_id][lr.food_name] += 1
            pair_rows.append({
                "stem": f"{pair.pid}_r{lr.region.region_no}", "set_id": str(pair.pid), "code": f"food-{lr.food_id}",
                "split": "", "raw_path": f"raw/{pair.pid}.jpg", "work_path": f"work1024/{pair.pid}.jpg",
                "raw_w": raw_size[0], "raw_h": raw_size[1], "work_w": work[0], "work_h": work[1],
                **{f"dish_{k}": "" for k in ("xmin", "ymin", "xmax", "ymax")},
                **{f"food_{k}": (getattr(box, k) if box else "") for k in ("xmin", "ymin", "xmax", "ymax")},
                "multi_food": multi_food, "source": SOURCE, "region_no": lr.region.region_no,
                "corrected": int(pair.corrected), "deleted": int(pair.deleted),
                "model_code": lr.model_code or "",
            })
        if pair_rows:
            included.append(pair)
            rows.extend(pair_rows)

    # --- 분할: 사진의 층화 클래스는 영역 번호가 가장 작은 행의 클래스다(행은 영역 번호 순)
    strata: dict[str, str] = {}
    for r in rows:
        strata.setdefault(r["set_id"], r["code"])
    split_map = split_photos(strata, previous)
    for r in rows:
        r["split"] = split_map[r["set_id"]]

    buf = io.StringIO()
    w = csv.DictWriter(buf, fieldnames=CORRECTION_FIELDS, lineterminator="\n")
    w.writeheader()
    w.writerows(rows)
    _write_atomic(out / "labels.csv", buf.getvalue().encode("utf-8"))
    _write_json(out / "split.json", {sid: split_map[sid] for sid in sorted(split_map, key=int)})
    classes = {f"food-{fid}": {"name": _pick_name(names[fid]), "food_id": fid} for fid in sorted(names)}
    _write_json(out / "classes.json", classes)

    # --- 통계
    per_class: dict[str, Counter] = defaultdict(Counter)
    for r in rows:
        per_class[r["code"]][r["split"]] += 1
    corrected_pairs = sum(p.corrected for p in included)
    photo_splits = Counter(split_map.values())
    stats = {
        "dataset_version": version,
        "source": SOURCE,
        "input_sha256": sha,
        "pairs": {"export": len(pairs), "included": len(included), "corrected": corrected_pairs,
                  "uncorrected": len(included) - corrected_pairs, "deleted": sum(p.deleted for p in included)},
        "rows": len(rows),
        "rows_by_kind": {"corrected": sum(r["corrected"] for r in rows),
                         "uncorrected": sum(1 - r["corrected"] for r in rows),
                         "deleted": sum(r["deleted"] for r in rows)},
        "rows_with_model_code": sum(1 for r in rows if r["model_code"]),
        "classes": len(classes),
        "split_counts": {s: sum(1 for r in rows if r["split"] == s) for s in SPLITS},
        "photo_split_counts": {s: photo_splits[s] for s in SPLITS},
        "per_class": {c: {s: per_class[c][s] for s in SPLITS} for c in classes},
        "period": {"eaten_at": _period([p.eaten_at for p in included]),
                   "approved_at": _period([p.approved_at for p in included])},
        "excluded": dict(excluded),
        "excluded_photo_recognition_ids": {r: sorted(set(excluded_ids[r])) for r in EXCLUDE_REASONS if excluded_ids[r]},
        "boxes": dict(boxes),
        "model_versions": dict(sorted(Counter(p.model for p in included).items())),
        "name_variants": {f"food-{fid}": dict(sorted(c.items())) for fid, c in sorted(names.items()) if len(c) > 1},
        "split": {
            "inherited_from_sha256": hashlib.sha256(inherit_split.read_bytes()).hexdigest() if inherit_split else None,
            "inherited_photos": sum(1 for sid in split_map if sid in (previous or {})),
            "new_photos": sum(1 for sid in split_map if sid not in (previous or {})),
            "previous_photos_absent": sum(1 for sid in (previous or {}) if sid not in split_map),
            "rule": ("photo unit, stratified by lowest-numbered labeled region class, "
                     + ("inherited kept, new photos in hash order to the split most below 80/10/10 of the class total"
                        if previous is not None else "80/10/10 by hash")),
        },
        "preprocessing": {"exif_transpose": True, "annotation_canvas": "upright", "box_input": "relative 0-1",
                          "work_long_side": WORK_LONG_SIDE, "jpeg_quality": JPEG_QUALITY, "min_box_px": MIN_BOX_PX},
    }
    _write_json(out / "stats.json", stats)
    (out / "BUILDING").unlink()
    if mlflow_uri:
        try:
            _log_to_mlflow(mlflow_uri, out, stats)
        except Exception as e:  # noqa: BLE001 - 서버가 죽어 있어도 빌드 결과는 유효하다
            log.warning("MLflow 기록 실패(%s): %s", mlflow_uri, e)
    else:
        log.info("MLFLOW_TRACKING_URI 없음: MLflow 기록 건너뜀")
    return stats


def _log_to_mlflow(uri: str, out: Path, stats: dict) -> None:
    import mlflow

    mlflow.set_tracking_uri(uri)
    mlflow.set_experiment("datasets")
    with mlflow.start_run(run_name=stats["dataset_version"]):
        mlflow.set_tags({"dataset_version": stats["dataset_version"], "source": SOURCE,
                         "input_sha256": stats["input_sha256"]})
        mlflow.log_params({"long_side": WORK_LONG_SIDE, "classes": stats["classes"], "rows": stats["rows"],
                           "pairs": stats["pairs"]["included"], "split": "80/10/10 by photo"})
        for name in ("stats.json", "classes.json", "split.json"):
            mlflow.log_artifact(str(out / name))
    log.info("MLflow 기록 완료 (%s)", uri)


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--export", required=True, type=Path, help="승인 쌍 내보내기 API 응답을 저장한 JSON 파일")
    p.add_argument("--version", required=True, help="데이터셋 버전 이름(예: correction-v1). 출력 디렉터리 이름이 된다")
    p.add_argument("--out", required=True, type=Path, help="출력 루트. 그 아래 <version>/ 생성")
    p.add_argument("--inherit-split", type=Path, help="이전 버전 split.json. 이전 사진의 분할을 유지한다")
    a = p.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s", stream=sys.stdout)
    try:
        stats = build(export=a.export, version=a.version, out_root=a.out, inherit_split=a.inherit_split,
                      mlflow_uri=os.environ.get("MLFLOW_TRACKING_URI"))
    except BuildError as e:
        log.error("%s", e)
        return 2
    log.info("완료: 쌍 %d/%d, 행 %d, 클래스 %d, 분할 %s, 제외 %s", stats["pairs"]["included"], stats["pairs"]["export"],
             stats["rows"], stats["classes"], stats["split_counts"], {k: v for k, v in stats["excluded"].items() if v})
    return 0


if __name__ == "__main__":
    sys.exit(main())
