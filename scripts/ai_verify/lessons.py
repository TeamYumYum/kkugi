#!/usr/bin/env python3
"""리뷰 기록에서 반복된 결함을 세어 리뷰 전에 읽을 목록으로 만든다.

    python scripts/ai_verify/lessons.py > scripts/ai_verify/lessons.md

유형과 확인 방법은 사람이 `lessons.json`에 정하고, 이 명령은 건수와 최근 사례를 채운다.
건수는 낱말로 찾은 값이라 정확한 분류가 아니라 순서를 정하는 참고치다. 한 결함이 여러 유형에 들어갈 수 있다.
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402
import recall  # noqa: E402

SOURCE = Path(__file__).resolve().parent / "lessons.json"


def confirmed(text: str, collect) -> list[str]:
    """처리 표에서 채택·후속인 결함의 한 줄 요지."""
    lines = collect._unfenced(text.splitlines())
    for index, line in enumerate(lines):
        header = collect._cells(line) if line.lstrip().startswith("|") else []
        if "처리" not in header:
            continue
        at = next((i for i, name in enumerate(header) if name.startswith("결함") or name == "내용"), None)
        if at is None:
            continue
        found = []
        for row in lines[index + 2:]:
            if not row.lstrip().startswith("|"):
                break
            cells = collect._cells(row)
            if len(cells) >= len(header) and cells[header.index("처리")].strip("*").startswith(recall.VALID):
                found.append(cells[at])
        return found
    return []


def render(reviews: dict[str, list[str]], lessons: list[dict]) -> str:
    total = sum(len(found) for found in reviews.values())
    counted = []
    for lesson in lessons:
        hits = {key: sum(bool(re.search(lesson["pattern"], text)) for text in found) for key, found in reviews.items()}
        counted.append((sum(hits.values()), sum(n > 0 for n in hits.values()), lesson))
    lines = ["# 리뷰에서 반복된 결함", "",
             f"리뷰 {len(reviews)}건의 확정된 결함 {total}건에서 뽑았다. 구현을 끝내기 전과 리뷰를 시작하기 전에 읽는다.",
             "이 파일은 `lessons.py`가 만든다. 유형을 더하거나 고치려면 `lessons.json`을 고친다.", ""]
    for hits, works, lesson in sorted(counted, key=lambda item: -item[0]):
        links = ", ".join(f"[{key}](../../docs/reviews/S15P31E101-{key}.md)" for key in lesson["examples"])
        lines += [f"## {lesson['title']}", "", f"- 건수: 결함 {hits}건, 작업 {works}개 (낱말로 찾은 참고치)",
                  f"- 확인: {lesson['check']}", f"- 사례: {links}", ""]
    return "\n".join(lines).rstrip() + "\n"


def main() -> int:
    common.setup_streams()
    project = common.repo_root(Path.cwd())
    collect = common.load_harness(project, "metrics/collect.py", "ai_verify_collect")
    reviews = {p.stem: confirmed(p.read_text(encoding="utf-8"), collect)
               for p in sorted((project / "docs/reviews").glob("*.md"))}
    print(render(reviews, json.loads(SOURCE.read_text(encoding="utf-8"))), end="")
    return 0


if __name__ == "__main__":
    sys.exit(main())
