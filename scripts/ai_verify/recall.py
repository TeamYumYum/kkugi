#!/usr/bin/env python3
"""두 리뷰 세션의 겹침으로 AI 리뷰가 놓친 결함 수를 추정한다.

엄격 단계에서는 R1과 R2가 서로를 보지 않고 같은 diff를 리뷰한다. 두 세션이 따로 찾은 결함이 얼마나 겹치는지 알면
둘 다 놓친 결함 수를 포획-재포획(Chapman 추정)으로 어림할 수 있다.

    python scripts/ai_verify/recall.py [docs/reviews]

두 세션이 완전히 독립이고 결함마다 찾기 쉬운 정도가 같다는 가정을 쓴다. 같은 모델은 같은 결함을 함께 놓치기 쉬우므로
실제로 놓친 수는 이 추정보다 많을 가능성이 크다.
"""

from __future__ import annotations

import re
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402

SEVERITIES = ("높음", "중간", "낮음", "참고")
# `R2 N1`, `R2 참고`처럼 번호 표기가 다른 칸도 있어 collect.py보다 넓게 본다
MARK = {n: re.compile(rf"(?<![A-Za-z0-9])R{n}(?!\d)") for n in (1, 2)}
VALID = ("채택", "후속")  # 기각과 판단 필요는 결함으로 확정되지 않았다


def rows(text: str, collect) -> list[tuple[str, bool, bool]]:
    """처리 표에서 확정된 결함의 (심각도, R1이 찾음, R2가 찾음)."""
    lines = collect._unfenced(text.splitlines())
    start = next((i for i, line in enumerate(lines) if collect.REVIEW_SECTION_HEADING.match(line)), 0)
    for index in range(start, len(lines)):
        header = collect._cells(lines[index]) if lines[index].lstrip().startswith("|") else []
        if "처리" not in header:
            continue
        pair = next(((header.index(a), header.index(b)) for a, b in collect.SESSION_COLUMNS if {a, b} <= set(header)), None)
        if pair is None and "발견" not in header:
            return []
        found = []
        for line in lines[index + 2:]:
            if not line.lstrip().startswith("|"):
                break
            cells = collect._cells(line)
            if len(cells) < len(header) or not cells[header.index("처리")].strip("*").startswith(VALID):
                continue
            severity = cells[header.index("심각도")][:2] if "심각도" in header else "미기재"
            if pair:
                first, second = collect._found(cells[pair[0]]), collect._found(cells[pair[1]])
            else:
                cell = cells[header.index("발견")]
                first, second = bool(MARK[1].search(cell) or collect.FIRST_SESSION.search(cell)), \
                    bool(MARK[2].search(cell) or collect.SECOND_SESSION.search(cell))
            if first or second:
                found.append((severity, first, second))
        return found
    return []


def estimate(both: int, only_first: int, only_second: int) -> dict:
    first, second, union = both + only_first, both + only_second, both + only_first + only_second
    total = (first + 1) * (second + 1) / (both + 1) - 1
    return {"union": union, "both": both, "total": total,
            "r1": both / second if second else 0.0, "r2": both / first if first else 0.0,
            "pair": union / total if total else 0.0}


def main(argv: list[str] | None = None) -> int:
    common.setup_streams()
    args = sys.argv[1:] if argv is None else argv
    project = common.repo_root(Path.cwd())
    collect = common.load_harness(project, "metrics/collect.py", "ai_verify_collect")
    files, counts = 0, {}
    for path in sorted((Path(args[0]) if args else project / "docs/reviews").glob("*.md")):
        text = path.read_text(encoding="utf-8")
        if not all(re.search(rf"\b{session}\b", text) for session in ("R1", "R2")):
            continue
        found = rows(text, collect)
        files += bool(found)  # 템플릿 문구에만 R1과 R2가 나오는 한 세션 리뷰를 세지 않는다
        for severity, first, second in found:
            for key in (severity, "전체", *(["참고 제외"] if severity != "참고" else [])):
                counts.setdefault(key, Counter())[(first, second)] += 1
    print(f"확정된 결함이 있는 두 세션 리뷰 {files}건\n")
    print("| 심각도 | 확정 결함 | 둘 다 찾음 | R1이 찾은 비율 | R2가 찾은 비율 | 둘을 합친 비율(추정) | 둘 다 놓침(추정) |")
    print("| --- | ---: | ---: | ---: | ---: | ---: | ---: |")
    for key in ("전체", "참고 제외", *SEVERITIES):
        if c := counts.get(key):
            e = estimate(c[True, True], c[True, False], c[False, True])
            print(f"| {key} | {e['union']} | {e['both']} | {e['r1']:.0%} | {e['r2']:.0%} | {e['pair']:.0%} | {e['total'] - e['union']:.0f} |")
    return 0


if __name__ == "__main__":
    sys.exit(main())
