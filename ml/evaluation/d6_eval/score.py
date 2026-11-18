"""W11 채점: 영역 대응, 영역별 Top3, 군집 단위 신뢰구간(S15P31E101-745).

기준은 `w11-config.json`에서 읽는다. 대응은 `food_scoring.matching`(IoU 1/2 이상, 개수 최대 → IoU 합 최대),
재표본은 `food_scoring.resampling.draws`(SHA256 결정 스트림)를 그대로 쓴다.

- 탐지 상자가 하나 이하라 서빙이 사진 전체를 분류한 영역(box None)은 그 사진에서 가장 큰 대상에 대응한다.
- 맞음은 대응한 영역의 상위 `top_k` 후보를 정준 ID로 바꾼 값에 정답 정준 ID가 있거나, sim 표 쌍(정답, 후보 코드)이 있을 때다.
- 대응하지 못한 대상은 틀림이다. 어느 정답 물체(제외 대상 포함)와도 IoU 1/2 미만인 영역 수를 따로 센다.
"""

from __future__ import annotations

from collections import defaultdict
from dataclasses import dataclass
from fractions import Fraction

import numpy as np

from evaluation.food_scoring.matching import match
from evaluation.food_scoring.numbers import iou
from evaluation.food_scoring.resampling import draws, quantile

from evaluation.d6_eval.truth import TruthPhoto


@dataclass(frozen=True)
class Region:
    box: tuple[float, float, float, float] | None  # 정방향 0~1 [x0, y0, x1, y1]. 사진 전체 영역이면 None
    codes: tuple[str, ...]


@dataclass(frozen=True)
class ObjectResult:
    id: str
    photo_id: str
    matched: bool
    hit: bool
    supported: bool
    setting: str
    area: str
    small: bool


def regions_from_serving(regions, top_k: int) -> list[Region]:
    """서빙 `vision_service.Region`(box는 xywh 0~1)을 채점 영역으로 바꾼다."""
    out = []
    for r in regions:
        box = None
        if r.box is not None:
            x, y, w, h = r.box
            box = (float(x), float(y), float(x + w), float(y + h))
        out.append(Region(box, tuple(c.food.code for c in r.candidates[:top_k])))
    return out


def _setting(n: int, cfg: dict) -> str:
    for lo, hi, name in cfg["setting_size_buckets"]:
        if n >= lo and (hi is None or n <= hi):
            return name
    raise ValueError(f"상차림 크기 {n}가 구간 밖이다")


def _area(a: Fraction, cfg: dict) -> str:
    for lo, hi, name in cfg["area_buckets"]:
        if a >= Fraction(str(lo)) and (hi is None or a < Fraction(str(hi))):
            return name
    raise ValueError(f"면적 {a}가 구간 밖이다")


def _box(b) -> tuple[Fraction, ...]:
    return tuple(Fraction(str(v)) for v in b)


def score_photo(photo: TruthPhoto, regions: list[Region], *, to_canonical: dict, sim: set, cfg: dict):
    """(대상 물체 결과 목록, 대응 없는 영역 수)."""
    top_k, threshold = cfg["top_k"], Fraction(cfg["iou_min"])
    if threshold != Fraction(1, 2):
        raise ValueError("대응 기준은 IoU 1/2만 지원한다(food_scoring.matching)")
    targets = [o for o in photo.objects if o.target]
    setting = _setting(len(targets), cfg) if targets else None
    small = cfg["small_dish"]

    boxed = {j: _box(r.box) for j, r in enumerate(regions) if r.box is not None}
    pairs = dict((tid, j) for tid, j in match({o.id: o.box for o in targets}, boxed, len(regions))) if threshold == Fraction(1, 2) \
        else None
    if pairs is None:
        raise ValueError("대응 기준은 IoU 1/2만 지원한다(food_scoring.matching)")
    whole = [j for j, r in enumerate(regions) if r.box is None]
    if whole and targets:
        free = [o for o in targets if o.id not in pairs]
        if free:
            pairs[max(free, key=lambda o: (o.area, o.id)).id] = whole[0]

    results = []
    for o in targets:
        j = pairs.get(o.id)
        hit = False
        if j is not None and o.canonical_id is not None:
            codes = regions[j].codes[:top_k]
            hit = any(to_canonical.get(c) == o.canonical_id or (o.canonical_id, c) in sim for c in codes)
        results.append(ObjectResult(o.id, photo.photo_id, j is not None, hit, o.canonical_id is not None, setting,
                                    _area(o.area, cfg), len(targets) >= small["min_setting_size"] and o.area < Fraction(str(small["max_area"]))))

    used = set(pairs.values())
    unmatched = sum(1 for j, b in boxed.items()
                    if j not in used and not any(iou(o.box, b) >= threshold for o in photo.objects))
    return results, unmatched


def _metrics(cfg: dict) -> dict:
    """지표 이름 → (분모에 드는 물체 조건, 맞음 조건)."""
    m = {
        "top3_supported": (lambda r: r.supported, lambda r: r.hit),
        "top3_all": (lambda r: True, lambda r: r.hit),
        "detection": (lambda r: True, lambda r: r.matched),
        "top3_given_matched": (lambda r: r.supported and r.matched, lambda r: r.hit),
        "small_dish": (lambda r: r.supported and r.small, lambda r: r.hit),
    }
    for _, _, name in cfg["setting_size_buckets"]:
        m[f"top3_setting_{name}"] = (lambda r, n=name: r.supported and r.setting == n, lambda r: r.hit)
    for _, _, name in cfg["area_buckets"]:
        m[f"top3_area_{name}"] = (lambda r, n=name: r.supported and r.area == n, lambda r: r.hit)
    return m


def aggregate(results: list[ObjectResult], cluster_of: dict, cfg: dict) -> dict:
    """지표마다 정수 개수, 비율, 군집 재표본 95% 구간. 모든 지표가 같은 재표본 군집 순서를 쓴다."""
    clusters = sorted({cluster_of[r.photo_id] for r in results})
    index = {c: i for i, c in enumerate(clusters)}
    metrics = _metrics(cfg)
    per = {name: [[0, 0] for _ in clusters] for name in metrics}
    for r in results:
        i = index[cluster_of[r.photo_id]]
        for name, (in_base, ok) in metrics.items():
            if in_base(r):
                per[name][i][1] += 1
                per[name][i][0] += ok(r)

    boot = cfg["bootstrap"]
    names = list(metrics)
    samples = defaultdict(list)
    if clusters:
        hit_m = np.array([[per[n][i][0] for n in names] for i in range(len(clusters))], dtype=np.int64)
        n_m = np.array([[per[n][i][1] for n in names] for i in range(len(clusters))], dtype=np.int64)
        stream = draws(tuple(clusters))
        for _ in range(boot["repeats"]):
            counts = np.bincount([next(stream).cluster_index for _ in clusters], minlength=len(clusters))
            hits, ns = counts @ hit_m, counts @ n_m
            for k, name in enumerate(names):
                if ns[k]:
                    samples[name].append(Fraction(int(hits[k]), int(ns[k])))

    lo_p, hi_p = (Fraction(str(p)) for p in boot["interval"])
    out = {}
    for name in metrics:
        hits = sum(h for h, _ in per[name])
        n = sum(k for _, k in per[name])
        used = sum(1 for _, k in per[name] if k)
        s = samples[name]
        out[name] = {"hits": hits, "n": n, "rate": float(Fraction(hits, n)) if n else None, "clusters": used,
                     "enough_clusters": used >= cfg["min_clusters_per_group"],
                     "ci95": [float(quantile(s, lo_p)), float(quantile(s, hi_p))] if s else None,
                     "bootstrap_valid": len(s)}
    return out
