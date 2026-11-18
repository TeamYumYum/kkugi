"""D6 정답 라벨 형식 `d6-truth/1` 읽기와 검사(S15P31E101-745).

정답은 평가 대상 모델의 예측을 보지 않고 기록한다. 그래서 `predictions_seen`이 false여야 하고 라벨러(최종 검수자)는
사람 이름이어야 한다. 별도 에이전트의 AI 초안을 사람이 검수했으면 최상위 `draft`에 초안 출처와 SHA가 있다(2026-11-17 결정).
사진마다 군집 파일의 사진 ID(봉인 사진 SHA256)로 하나씩 있어야 한다. 상자는 정방향 사진 기준 [x0, y0, x1, y1]이고
너비·높이를 1로 본 0~1 값이다.

    {"schema": "d6-truth/1", "labeler": "<사람 이름>", "labeled_at": "...", "predictions_seen": false,
     "photos": [{"photo_id": "<sha256>", "status": "labeled" | "no_food" | "unreadable",
                 "objects": [{"id": "o1", "box": [x0, y0, x1, y1], "canonical_id": "<정준 ID>" | null, "name": "...",
                              "uncertain": false, "drink": false, "sauce": false}]}]}

`canonical_id`가 null이면 사전 밖 음식이다. 대상에는 들지만 지원 대상 지표의 분모에서는 빠진다.
불확실·음료·소스 표시가 있는 물체는 채점 대상이 아니다.
"""

from __future__ import annotations

import json
import re
from dataclasses import dataclass
from fractions import Fraction
from pathlib import Path

SCHEMA = "d6-truth/1"
STATUSES = ("labeled", "no_food", "unreadable")
FLAGS = ("uncertain", "drink", "sauce")
AI_ACTOR = re.compile(r"claude|codex|gpt|assistant|^local_", re.IGNORECASE)


@dataclass(frozen=True)
class TruthObject:
    id: str
    box: tuple[Fraction, Fraction, Fraction, Fraction]
    canonical_id: str | None
    uncertain: bool = False
    drink: bool = False
    sauce: bool = False

    @property
    def target(self) -> bool:
        return not (self.uncertain or self.drink or self.sauce)

    @property
    def area(self) -> Fraction:
        return (self.box[2] - self.box[0]) * (self.box[3] - self.box[1])


@dataclass(frozen=True)
class TruthPhoto:
    photo_id: str
    status: str
    objects: tuple[TruthObject, ...]


def _coord(v, where: str) -> Fraction:
    if isinstance(v, bool) or not isinstance(v, (int, float)):
        raise ValueError(f"{where}: 좌표는 숫자다")
    return Fraction(str(v))  # JSON에 적힌 십진 값 그대로


def _object(o: dict, where: str, allowed_ids: set[str]) -> TruthObject:
    if not isinstance(o, dict) or not isinstance(o.get("id"), str) or not o["id"]:
        raise ValueError(f"{where}: 물체 id가 없다")
    box = o.get("box")
    if not isinstance(box, list) or len(box) != 4:
        raise ValueError(f"{where}: 상자는 좌표 4개다")
    x0, y0, x1, y1 = (_coord(v, where) for v in box)
    if not (0 <= x0 < x1 <= 1 and 0 <= y0 < y1 <= 1):
        raise ValueError(f"{where}: 상자가 0~1 안의 [x0, y0, x1, y1]이 아니다")
    canonical = o.get("canonical_id")
    if canonical is not None and canonical not in allowed_ids:
        raise ValueError(f"{where}: 허용 목록에 없는 정준 ID {canonical!r}")
    flags = {}
    for k in FLAGS:
        v = o.get(k, False)
        if not isinstance(v, bool):
            raise ValueError(f"{where}: {k}는 true/false다")
        flags[k] = v
    return TruthObject(o["id"], (x0, y0, x1, y1), canonical, **flags)


def parse(doc: dict, *, scope_ids: set[str], allowed_ids: set[str]) -> list[TruthPhoto]:
    if not isinstance(doc, dict) or doc.get("schema") != SCHEMA:
        raise ValueError(f"정답 schema는 {SCHEMA}다")
    if doc.get("predictions_seen") is not False:
        raise ValueError("예측을 본 정답은 쓸 수 없다(predictions_seen이 false가 아니다)")
    labeler = doc.get("labeler")
    if not isinstance(labeler, str) or not labeler.strip() or AI_ACTOR.search(labeler):
        raise ValueError(f"라벨러가 사람 이름이 아니다: {labeler!r}")
    photos, seen = [], set()
    for p in doc.get("photos") or []:
        pid = p.get("photo_id") if isinstance(p, dict) else None
        if pid in seen:
            raise ValueError(f"사진 {pid}가 두 번 나온다")
        if pid not in scope_ids:
            raise ValueError(f"사진 {pid}가 군집 범위 밖이다")
        seen.add(pid)
        if p.get("status") not in STATUSES:
            raise ValueError(f"사진 {pid}: 상태는 {STATUSES} 중 하나다")
        objects = tuple(_object(o, f"사진 {pid}", allowed_ids) for o in p.get("objects") or [])
        if len({o.id for o in objects}) != len(objects):
            raise ValueError(f"사진 {pid}: 물체 id가 겹친다")
        if p["status"] != "labeled" and objects:
            raise ValueError(f"사진 {pid}: {p['status']} 사진에는 물체가 없어야 한다")
        photos.append(TruthPhoto(pid, p["status"], objects))
    missing = scope_ids - seen
    if missing:
        raise ValueError(f"정답이 없는 범위 사진이 {len(missing)}장이다")
    return photos


def load(path: str | Path, *, scope_ids: set[str], allowed_ids: set[str]) -> list[TruthPhoto]:
    return parse(json.loads(Path(path).read_text(encoding="utf-8")), scope_ids=scope_ids, allowed_ids=allowed_ids)
