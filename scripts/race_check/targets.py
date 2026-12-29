"""바뀐 backend 코드에서 동시성 위험을 살펴볼 자리를 고른다.

여기서 고른 자리가 버그라는 뜻은 아니다. Claude가 재현 테스트를 쓸 자리를 빠뜨리지 않게 하는 목록이다.
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path

MAIN = ["backend/src/main/java", "backend/src/main/resources/db/migration"]

# 지키는 장치. 지워지거나 바뀌면 가장 먼저 본다.
GUARDS = {
    "행 잠금": re.compile(r"PESSIMISTIC_\w+|(?i:\bfor update\b)|skip locked", re.I),
    "버전 비교": re.compile(r"@Version\b|OPTIMISTIC\w*"),
    "Redis 선점": re.compile(r"setIfAbsent"),
    # 조건을 붙인 갱신 한 문장으로 먼저 차지하는 방식. 조건은 이어 붙인 문자열 줄에 있을 때가 많다
    "조건부 갱신": re.compile(r"@Modifying\b|\"\s*(?i:update|where|and|set)\b"),
    "스케줄 잠금": re.compile(r"@SchedulerLock"),
    "유일 제약": re.compile(r"UniqueConstraint|unique\s*=\s*true|(?i:\bunique\b)|(?i:\bdrop\s+(?:index|key|constraint)\b)"),
    "트랜잭션 경계": re.compile(r"@Transactional|TransactionTemplate|REQUIRES_NEW"),
}
# 겹치면 틀어지기 쉬운 동작
RISKS = {
    "있는지 보고 쓰기": re.compile(r"\bexists\w*\(|\.isPresent\(|\.isEmpty\(|\.orElseGet\("),
    "읽어서 바꾸기": re.compile(r"\bfind\w*\(|\bcount\w*\("),
    "저장": re.compile(r"\.save\w*\(|\binsert\w*\(|\bdelete\w*\("),
    "외부 호출과 이벤트": re.compile(r"publishEvent\(|\bpublish\w*\(|\bnotify\w*\(|\bsend\w*\("),
    "비동기 실행": re.compile(r"@Async|@Scheduled|CompletableFuture|\bexecut\w*\("),
}
COMMENT = re.compile(r"^\s*(//|\*|/\*|--|import\b|package\b)")
HUNK = re.compile(r"^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@")


def signals(line: str) -> list[tuple[str, bool]]:
    """이 줄에서 찾은 신호. 두 번째 값은 지키는 장치인지다."""
    if COMMENT.match(line):
        return []
    found = [(name, True) for name, pattern in GUARDS.items() if pattern.search(line)]
    return found + [(name, False) for name, pattern in RISKS.items() if pattern.search(line)]


def scan(diff: str) -> list[dict]:
    """unified diff에서 신호가 있는 줄을 찾는다. 지운 줄은 지키는 장치일 때만 남긴다."""
    found, path, old_path, old, new = [], "", "", 0, 0
    old_left = new_left = 0  # 지운 SQL 주석("-- ")이 파일 머리("--- ")로 보이지 않게 hunk의 남은 줄을 센다
    for line in diff.splitlines():
        inside = old_left > 0 or new_left > 0
        if inside:
            old_left -= line[:1] in ("-", " ")
            new_left -= line[:1] in ("+", " ")
        if not inside and line.startswith("--- "):
            old_path = line[6:] if line.startswith("--- a/") else ""
        elif not inside and line.startswith("+++ "):
            path = line[6:] if line.startswith("+++ b/") else ""
        elif not inside and (match := HUNK.match(line)):
            old, new = int(match[1]), int(match[3])
            old_left, new_left = int(match[2] or 1), int(match[4] or 1)
        elif line.startswith("+"):
            found += [{"path": path, "line": new, "kind": kind, "guard": guard, "removed": False,
                       "code": line[1:].strip()} for kind, guard in signals(line[1:])]
            new += 1
        elif line.startswith("-"):
            found += [{"path": old_path, "line": old, "kind": kind, "guard": True, "removed": True,
                       "code": line[1:].strip()} for kind, guard in signals(line[1:]) if guard]
            old += 1
        elif line.startswith(" "):
            old, new = old + 1, new + 1
    # 지운 장치, 새 장치, 나머지 순서로 본다
    return sorted(found, key=lambda t: (not t["removed"], not t["guard"], t["path"], t["line"]))


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--base", default="origin/main")
    parser.add_argument("--head", default="HEAD")
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[2]
    done = subprocess.run(
        ["git", "-c", "core.quotepath=off", "diff", "--no-ext-diff", "--no-color", "--src-prefix=a/", "--dst-prefix=b/",
         "-U0", f"{args.base}...{args.head}", "--", *MAIN], cwd=root, capture_output=True, text=True, encoding="utf-8")
    if done.returncode:
        print(done.stderr.strip(), file=sys.stderr)
        return 2
    dirty = subprocess.run(["git", "status", "--porcelain", "--", *MAIN], cwd=root, capture_output=True, text=True, encoding="utf-8")
    if args.head == "HEAD" and dirty.stdout.strip():
        print("주의: 커밋하지 않은 변경이 있다. 이 목록에는 들어 있지 않다", file=sys.stderr)
    targets = scan(done.stdout)
    if not targets:
        print("동시성 신호가 있는 변경이 없다")
        return 0
    for t in targets:
        mark = "지운 장치" if t["removed"] else "지키는 장치" if t["guard"] else "위험 동작"
        print(f"- [{mark}] {t['kind']}: {t['path']}:{t['line']} `{t['code'][:120]}`")
    print(f"\n볼 자리 {len(targets)}곳")
    return 0


if __name__ == "__main__":
    sys.exit(main())
