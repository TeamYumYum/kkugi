"""411 탐지 캐시 재현 확인(S15P31E101-429 플랜 2.8).

새 실행 출력과 411 캐시(`det_w27.json`)를 같은 사진끼리 비교한다. 사진마다 크기와 상자 수가 같고, 상자가 IoU 0.99 이상으로
일대일 대응하며, 점수 차가 0.001 이하이고 질의가 같으면 "재현"이다. 하나라도 어긋나거나 비교한 사진이 0장이면 "불일치"와
차이 목록을 낸다. `--names`가 없으면 두 출력의 사진 합집합을 비교한다. 결과는 보고용이며 b의 완료 조건이 아니다(Q-429-5 A).
사진·모델을 읽지 않고 두 JSON만 읽는다.

    python -m detection.reproduce --new OUT.json --old det_w27.json [--names NAMES.txt] --report REPORT.json
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from detection.owlv2_detect import canonical_bytes, check_output_paths, write_new
from guard.exit_codes import run_cli
from guard.paths import reject_sealed

IOU_MIN = 0.99
SCORE_TOL = 0.001
REPRODUCED = "재현"
MISMATCH = "불일치"


def iou(a: list[float], b: list[float]) -> float:
    ix = max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    inter = ix * iy
    union = (a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - inter
    return inter / union if union > 0 else 0.0


def match_photo(new: dict, old: dict, iou_min: float = IOU_MIN, score_tol: float = SCORE_TOL) -> list[str]:
    """한 사진의 차이 목록을 돌려준다. 빈 목록이면 재현이다. 대응은 IoU가 큰 쌍부터 탐욕적으로 고른다."""
    if list(new["size"]) != list(old["size"]):
        return [f"크기 {new['size']} != {old['size']}"]
    a, b = new["dets"], old["dets"]
    if len(a) != len(b):
        return [f"상자 수 {len(a)} != {len(b)}"]
    pairs = sorted(((iou(x["box"], y["box"]), i, j) for i, x in enumerate(a) for j, y in enumerate(b)), reverse=True)
    used_a, used_b, problems = set(), set(), []
    for value, i, j in pairs:
        if i in used_a or j in used_b:
            continue
        used_a.add(i)
        used_b.add(j)
        if value < iou_min:
            problems.append(f"상자 {a[i]['box']}↔{b[j]['box']} IoU {value:.4f} < {iou_min}")
        elif abs(a[i]["score"] - b[j]["score"]) > score_tol + 1e-12:
            problems.append(f"상자 {a[i]['box']} 점수 {a[i]['score']} vs {b[j]['score']}")
        elif a[i].get("query") != b[j].get("query"):
            problems.append(f"상자 {a[i]['box']} 질의 {a[i].get('query')!r} vs {b[j].get('query')!r}")
    return problems


def compare_outputs(new: dict, old: dict, names: list[str] | None = None, iou_min: float = IOU_MIN,
                    score_tol: float = SCORE_TOL) -> dict:
    names = sorted(names if names is not None else set(new) | set(old))
    mismatches = {}
    for name in names:
        if name not in new or name not in old:
            mismatches[name] = [f"사진 없음(new {name in new}, old {name in old})"]
            continue
        problems = match_photo(new[name], old[name], iou_min, score_tol)
        if problems:
            mismatches[name] = problems
    return {"verdict": MISMATCH if mismatches or not names else REPRODUCED, "photos": len(names),
            "iou_min": iou_min, "score_tol": score_tol, "mismatches": mismatches}


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--new", required=True)
    ap.add_argument("--old", required=True)
    ap.add_argument("--names", help="비교할 사진 이름 목록(한 줄에 하나). 없으면 두 출력의 사진 합집합")
    ap.add_argument("--report", required=True)
    args = ap.parse_args(argv)
    reject_sealed(args.new, args.old, args.names, args.report)
    check_output_paths(args.report, None, None)
    new = json.loads(Path(args.new).read_text(encoding="utf-8"))
    old = json.loads(Path(args.old).read_text(encoding="utf-8"))
    names = None
    if args.names:
        names = [line.strip() for line in Path(args.names).read_text(encoding="utf-8").splitlines() if line.strip()]
    report = compare_outputs(new, old, names)
    write_new(args.report, canonical_bytes(report))
    print(json.dumps({"verdict": report["verdict"], "photos": report["photos"],
                      "mismatched": len(report["mismatches"])}, ensure_ascii=False))


if __name__ == "__main__":
    sys.exit(run_cli(main))
