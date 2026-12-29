"""동시성 재현 테스트를 돌려 버그가 진짜인지 판정한다.

판정은 AI의 의견이 아니라 테스트 결과로만 한다. 테스트 클래스는 두 종류의 메서드를 가져야 한다.
- `혼자_`로 시작하는 대조 테스트: 같은 동작을 차례로 실행한다. 늘 통과해야 한다.
- `겹쳐_`로 시작하는 겹침 테스트: 같은 동작을 겹쳐 실행하고 결과가 차례로 한 것과 같은지 본다.
  반복하려면 `@RepeatedTest(value = 3, name = "{displayName} {currentRepetition}")`을 쓴다.
"""
from __future__ import annotations

import argparse
import re
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

ALONE, OVERLAP = "혼자_", "겹쳐_"
CONFIRMED, NOT_SEEN, GUARDED, UNKNOWN = "재현됨", "재현 안 됨", "막혀 있음", "판정 불가"
ASSERTION = re.compile(r"AssertionError|AssertionFailedError|MultipleFailuresError|ComparisonFailure")
LOCK = re.compile(r"LockModeType\.PESSIMISTIC_\w+")


def read_cases(folder: Path) -> list[dict]:
    cases = []
    for path in sorted(folder.glob("*.xml")):
        for case in ET.parse(path).getroot().iter("testcase"):
            failure = case.find("failure") if case.find("failure") is not None else case.find("error")
            cases.append({
                "name": case.get("name", ""),
                "skipped": case.find("skipped") is not None,
                "failure": None if failure is None else failure.get("type", "") or "unknown",
                "message": "" if failure is None else (failure.get("message") or "").strip().splitlines()[:1],
            })
    return cases


def is_kind(name: str, prefix: str) -> bool:
    return name.startswith(prefix)


def judge(cases: list[dict]) -> tuple[str, str]:
    """결과와 이유. 확인하지 못한 것을 통과나 버그로 세지 않는다."""
    alone = [c for c in cases if is_kind(c["name"], ALONE)]
    overlap = [c for c in cases if is_kind(c["name"], OVERLAP)]
    if len(alone) + len(overlap) != len(cases):
        return UNKNOWN, f"이름이 `{ALONE}`나 `{OVERLAP}`로 시작하지 않는 테스트가 있다. 반복 테스트에는 name = \"{{displayName}} {{currentRepetition}}\"을 준다"
    if not alone or not overlap:
        return UNKNOWN, "대조 테스트와 겹침 테스트가 모두 있어야 한다"
    if any(c["skipped"] for c in cases):
        return UNKNOWN, "건너뛴 테스트가 있다"
    if any(c["failure"] for c in alone):
        return UNKNOWN, "차례로 실행해도 실패한다. 동시성 문제가 아니거나 테스트가 틀렸다"
    failed = [c for c in overlap if c["failure"]]
    if any(not ASSERTION.search(c["failure"]) for c in failed):
        return UNKNOWN, "결과 비교가 아닌 예외로 실패했다. 예상한 예외면 테스트가 직접 확인하게 고친다"
    if failed:
        return CONFIRMED, f"겹침 {len(overlap)}회 중 {len(failed)}회 결과가 틀어졌고, 차례로 실행하면 통과했다"
    return NOT_SEEN, f"겹침 {len(overlap)}회 모두 결과가 맞았다"


def combine(normal: tuple[str, str], unlocked: tuple[str, str] | None) -> tuple[str, str]:
    """잠금을 지운 사본의 결과로, 통과한 테스트가 정말 버그를 볼 수 있는지 확인한다."""
    if normal[0] != NOT_SEEN or unlocked is None:
        return normal
    if unlocked[0] == CONFIRMED:
        return GUARDED, "지금 코드는 맞고, 잠금을 지우면 같은 테스트가 실패한다"
    return UNKNOWN, f"잠금을 지워도 버그가 보이지 않는다({unlocked[1]}). 테스트가 겹침을 만들지 못했거나 다른 장치가 지킨다"


def run(root: Path, test: str) -> tuple[str, str]:
    results = root / "backend/build/test-results/mysqlTest"
    shutil.rmtree(results, ignore_errors=True)
    done = subprocess.run(["./gradlew", "mysqlTest", "--tests", test, "--rerun", "--console=plain"],
                          cwd=root / "backend", capture_output=True, text=True, encoding="utf-8")
    cases = read_cases(results) if results.is_dir() else []
    if not cases:
        tail = "\n".join((done.stdout + done.stderr).strip().splitlines()[-25:])
        return UNKNOWN, f"테스트가 돌지 않았다\n{tail}"
    for case in cases:
        if case["failure"]:
            print(f"  실패: {case['name']} {' '.join(case['message'])[:200]}")
    verdict = judge(cases)
    if done.returncode and verdict[0] == NOT_SEEN:
        return UNKNOWN, "테스트는 통과했지만 Gradle이 실패했다"
    return verdict


def without_lock(root: Path, where: str) -> Path:
    """잠금 한 곳을 지운 사본을 만든다. 작업 중인 파일은 바꾸지 않는다."""
    name, _, number = where.rpartition(":")
    root = root.resolve()
    source = (root / name).resolve()
    if not number.isdigit() or not source.is_file() or not source.is_relative_to(root):
        raise SystemExit(f"{where}은 저장소 안의 `파일:줄`이 아니다")
    path = source.relative_to(root)
    copy = Path(tempfile.mkdtemp(prefix="race-check-"))
    shutil.copytree(root, copy / "repo", ignore=shutil.ignore_patterns(".git", "node_modules", "build", "android", "ml"))
    target = copy / "repo" / path
    lines = target.read_text(encoding="utf-8").splitlines(keepends=True)
    index = int(number) - 1
    changed = LOCK.sub("LockModeType.NONE", lines[index]) if 0 <= index < len(lines) else None
    if changed is None or changed == lines[index]:
        shutil.rmtree(copy)
        raise SystemExit(f"{where}에 PESSIMISTIC 잠금이 없다")
    lines[index] = changed
    target.write_text("".join(lines), encoding="utf-8")
    return copy


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--test", required=True, help="테스트 클래스 이름")
    parser.add_argument("--without-lock", metavar="파일:줄", help="통과하면 이 잠금을 지운 사본에서도 돌려 테스트를 확인한다")
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[2]
    normal, unlocked = run(root, args.test), None
    if normal[0] == NOT_SEEN and args.without_lock:
        copy = without_lock(root, args.without_lock)
        try:
            print("잠금을 지운 사본:")
            unlocked = run(copy / "repo", args.test)
        finally:
            shutil.rmtree(copy, ignore_errors=True)
    verdict, reason = combine(normal, unlocked)
    print(f"{verdict}: {reason}")
    return {GUARDED: 0, NOT_SEEN: 0, CONFIRMED: 1, UNKNOWN: 2}[verdict]


if __name__ == "__main__":
    sys.exit(main())
