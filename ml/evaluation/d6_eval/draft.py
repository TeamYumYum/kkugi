"""별도 에이전트의 D6 초안 묶음을 라벨링 화면용 `d6-draft/1` 하나로 합친다(S15P31E101-745).

에이전트는 프로젝트를 모르고, 순번 이름의 정방향 축소 사진과 사전 이름 목록만 보고 묶음별 초안을 쓴다.
이 모듈은 순번을 사진 ID로 되돌리고, 사전 이름을 정준 ID로 바꾼다. 사전에 없는 이름은 "사전 밖"으로 둔다.
상자는 0~1로 자르고, 넓이가 없는 상자는 버린다. 초안은 사람이 검수하기 전까지 정답이 아니다.

    cd ml && python -m evaluation.d6_eval.draft --index <index.json> --outs <out 폴더> --mapping <매핑> --sim <sim 표> \\
        --by "<초안 출처>" --out <draft.json>
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path

DRAFT_SCHEMA = "d6-draft/1"
FLAGS = ("uncertain", "drink", "sauce")


def catalog(mapping: dict, sim: dict) -> dict:
    names = {r["name"]: r["canonical_id"] for r in mapping["rows"]}
    names.update({e["name"]: e["id"] for e in sim.get("eval_only_ids", [])})
    return names


def merge(index: list[dict], outs: list[dict], names: dict, by: str) -> tuple[dict, dict]:
    """(초안 문서, 통계). index는 [{"index", "photo_id"}], outs는 에이전트 묶음 결과다."""
    photo_of = {row["index"]: row["photo_id"] for row in index}
    photos, stats = {}, {"photos": 0, "objects": 0, "outside": 0, "dropped_boxes": 0, "duplicate_index": 0}
    for out in outs:
        for p in out.get("photos", []):
            i = p.get("index")
            if i not in photo_of or p.get("status") not in ("labeled", "no_food", "unreadable"):
                continue
            if photo_of[i] in photos:
                stats["duplicate_index"] += 1
                continue
            objects = []
            for o in p.get("objects", []) if p["status"] == "labeled" else []:
                try:
                    x0, y0, x1, y1 = (min(1.0, max(0.0, float(v))) for v in o["box"])
                except (KeyError, TypeError, ValueError):
                    stats["dropped_boxes"] += 1
                    continue
                if not (x0 < x1 and y0 < y1):
                    stats["dropped_boxes"] += 1
                    continue
                name = str(o.get("name") or "").strip()
                canonical = names.get(name)
                entry = {"id": f"o{len(objects) + 1}", "box": [round(v, 4) for v in (x0, y0, x1, y1)],
                         "canonical_id": canonical, "name": name or None, "outside": canonical is None and bool(name)}
                entry.update({k: bool(o.get(k, False)) for k in FLAGS})
                stats["outside"] += entry["outside"]
                objects.append(entry)
            photos[photo_of[i]] = {"photo_id": photo_of[i], "status": p["status"], "objects": objects}
            stats["objects"] += len(objects)
    stats["photos"] = len(photos)
    stats["missing"] = len(photo_of) - len(photos)
    ordered = [photos[photo_of[i]] for i in sorted(photo_of) if photo_of[i] in photos]
    return {"schema": DRAFT_SCHEMA, "by": by, "photos": ordered}, stats


def main(argv: list[str] | None = None) -> None:
    p = argparse.ArgumentParser(description="D6 에이전트 초안 합치기")
    for name in ("--index", "--outs", "--mapping", "--sim", "--by", "--out"):
        p.add_argument(name, required=True)
    args = p.parse_args(argv)
    names = catalog(json.loads(Path(args.mapping).read_text(encoding="utf-8")),
                    json.loads(Path(args.sim).read_text(encoding="utf-8")))
    outs = [json.loads(f.read_text(encoding="utf-8")) for f in sorted(Path(args.outs).glob("draft_*.json"))]
    doc, stats = merge(json.loads(Path(args.index).read_text(encoding="utf-8")), outs, names, args.by)
    Path(args.out).write_text(json.dumps(doc, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(json.dumps(stats, ensure_ascii=False))


if __name__ == "__main__":
    main()
