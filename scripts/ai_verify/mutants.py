#!/usr/bin/env python3
"""PR이 바꾼 backend 줄에 결함을 하나씩 넣고, 테스트가 그 결함을 잡는지 본다.

테스트가 통과했다는 사실은 테스트가 결함을 잡는다는 증거가 아니다. 결함을 넣어도 통과하면 그 줄은 검증되지 않았다.
비용과 소음을 줄이려고 바뀐 줄만 보고, 한 줄에 결함을 하나만 넣고, 로그 같은 줄은 건너뛴다.

    python scripts/ai_verify/mutants.py --base origin/main --head HEAD --out report.json

별도 worktree에서 돌리므로 작업 트리를 바꾸지 않는다. JDK 25가 필요하고, `mysql` 태그 테스트에는 Docker가 필요하다.
종료 코드: 살아남은 결함 없음 0, 있음 1, 실행 불가 2.
"""

from __future__ import annotations

import argparse
import concurrent.futures
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import threading
import time
from dataclasses import asdict, dataclass, field
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402

MAIN, TEST = "backend/src/main/java/", "backend/src/test/java/"
CONTROL_RUNS, CONFIRM_RUNS = 5, 2  # 결함을 잡은 테스트를 원래 코드와 결함 코드에서 다시 돌리는 횟수
MAX_FLAKY = 5  # 간헐 실패로 빼는 테스트 수 상한. 넘으면 환경 문제로 본다
SLOW_TAGS = ("rewardCrash", "mealConcurrency1m")
MYSQL_TAG = "mysql"
# 시간 초과는 느린 환경 때문일 수도 있어 잡은 것으로 세지 않는다
KILLED, SURVIVED, INVALID, NO_TEST, TIMEOUT = "잡음", "놓침", "컴파일 불가", "테스트 없음", "시간 초과"
UNSURE = "판단 불가"  # 테스트가 실패했다는 증거 없이 실행기가 끝났다. JVM이 뜨지 못해도 종료 코드는 1이다
# 결함을 넣어도 동작 검증과 상관없는 줄. 여기에 넣으면 고칠 필요 없는 경고만 늘어난다
ARID = re.compile(r"^\s*(?:log\.|logger\.|import |package |//|\*|/\*|@(?!Transactional|Lock)|meter\w*\.|\w*[mM]etrics?\.)")
CONTROL = re.compile(r"^\s*(?:return|throw|if|else|for|while|switch|case|try|catch|do|break|continue|yield|super|this)\b")

STRING = re.compile(r'"(?:[^"\\]|\\.)*"')
SQL = re.compile(r"\b(?:select|update|delete|where|and|or|from|join|on|when)\b", re.IGNORECASE)


@dataclass
class Mutant:
    path: str
    line: int
    operator: str
    before: str
    after: str
    status: str = ""
    tests: list[str] = field(default_factory=list)
    killed_by: str = ""


def balanced(text: str) -> bool:
    return text.count("(") == text.count(")") and text.count("{") == text.count("}")


def strip_comment(line: str) -> str:
    """줄 끝 주석을 뗀다. 문자열 안의 `//`(URL)는 주석이 아니다."""
    return line[: STRING.sub(lambda m: "_" * len(m[0]), line).find("//")].rstrip() if "//" in STRING.sub("", line) else line.rstrip()


def swap(body: str, pairs: tuple) -> str | None:
    """연산자 하나를 바꾼다. 오류 문구 안의 연산자는 바꿔도 동작이 같으므로 SQL 문자열일 때만 문자열을 본다."""
    code = STRING.sub(lambda m: m[0] if SQL.search(m[0]) else "_" * len(m[0]), body)
    for old, new in pairs:
        if (at := code.find(old)) >= 0:
            return body[:at] + new + body[at + len(old):]
    return None


def is_logic(line: str) -> bool:
    """대입이나 호출이 있어 틀릴 수 있는 줄인가. 결함을 만들지 못한 줄을 셀 때 쓴다."""
    return not ARID.match(line) and not line.strip().startswith("@") and bool(re.search(r"[^=!<>]=(?!=)|\w\(", strip_comment(line)))


def mutate_line(line: str, previous: str) -> tuple[str, str] | None:
    """한 줄에 넣을 결함 하나. 앞의 규칙이 우선이다. 이 저장소에서 실제로 문제가 된 종류를 앞에 둔다."""
    body = strip_comment(line)
    if not body.strip() or ARID.match(line):
        return None
    if "Propagation.REQUIRES_NEW" in body:
        return "새 트랜잭션 합치기", body.replace("Propagation.REQUIRES_NEW", "Propagation.REQUIRED")
    if re.match(r"^\s*@Transactional\b", body) and balanced(body) and "readOnly = true" not in body:
        return "트랜잭션 제거", re.sub(r"@Transactional\b(?:\(.*\))?", "", body)
    if re.match(r"^\s*@Lock\(.*\)$", body):
        return "잠금 제거", re.sub(r"@Lock\(.*\)", "", body)
    starts = previous.strip() == "" or previous.rstrip().endswith((";", "{", "}", ":")) or previous.strip().startswith(("//", "*", "@"))
    if starts and balanced(body) and re.match(r"^\s*[\w.]+\.publish\w*\(.*\);$", body):
        return "이벤트 발행 제거", re.match(r"^\s*", body)[0] + ";"
    if match := re.match(r"^(\s*(?:\} else )?if \()(.*)(\) \{)$", body):
        if balanced(match[2]):
            return "조건 반전", f"{match[1]}!({match[2]}){match[3]}"
    if made := swap(body, ((" <= ", " < "), (" >= ", " > "), (" < ", " <= "), (" > ", " >= "))):
        return "경계 변경", made
    if made := swap(body, ((" && ", " || "), (" || ", " && "), (" == ", " != "), (" != ", " == "))):
        return "논리 변경", made
    if match := re.match(r"^(\s*return )(true|false);$", body):
        return "반환값 반전", f"{match[1]}{'false' if match[2] == 'true' else 'true'};"
    if starts and balanced(body) and not CONTROL.match(body) and re.match(r"^\s*[a-z]\w*(?:\.\w+)*\(.*\);$", body):
        return "호출 제거", re.match(r"^\s*", body)[0] + ";"
    return None


def only_logs(text: list[str], number: int) -> bool:
    """number번째 줄에서 열린 블록과 이어지는 else 블록이 로그만 남기는가. 이런 조건은 뒤집어도 동작이 같다."""
    depth, statements = 0, []
    for line in text[number - 1:]:
        body = line.strip()
        if depth and not body.startswith("}"):
            statements.append(body)
        depth += line.count("{") - line.count("}")
        if depth <= 0:
            break
    joined = re.split(r";\s*", " ".join(statements).strip().rstrip(";"))
    return all(re.match(r"^(?:log|logger)\.\w+\(", part) for part in joined)


def changed_lines(project: Path, base: str, head: str) -> dict[str, list[int]]:
    """head 기준으로 더하거나 바꾼 줄 번호."""
    diff = common.git(project, "diff", "--unified=0", "--no-renames", "--diff-filter=AM", base, head, "--", MAIN)
    result, path = {}, None
    for line in diff.splitlines():
        if line.startswith("+++ b/"):
            path = line[6:]
        elif match := re.match(r"^@@ -\S+ \+(\d+)(?:,(\d+))? @@", line):
            start, count = int(match[1]), int(match[2] or 1)
            result.setdefault(path, []).extend(range(start, start + count))
    return result


def removed_logic(project: Path, base: str, head: str) -> list[str]:
    """새 줄 없이 지우기만 한 묶음이 있는 파일. 지운 코드에는 결함을 넣을 수 없어 따로 알린다."""
    diff = common.git(project, "diff", "--unified=0", "--no-renames", base, head, "--", MAIN)
    result, path, only_removed = [], "", False
    for line in diff.splitlines():
        if line.startswith("--- "):
            path, only_removed = line[6:], False
        elif match := re.match(r"^@@ -\S+ \+\d+(?:,(\d+))? @@", line):
            only_removed = match[1] == "0"
        elif only_removed and line.startswith("-") and (is_logic(line[1:]) or line[1:].strip().startswith("@")):
            result.append(path)
    return list(dict.fromkeys(result))


def make_mutants(sources: dict[str, str], lines: dict[str, list[int]]) -> list[Mutant]:
    mutants = []
    for path, numbers in sorted(lines.items()):
        text = sources[path].splitlines()
        for number in numbers:
            previous = text[number - 2] if number > 1 else ""
            made = mutate_line(text[number - 1], previous)
            if made and not (made[0] == "조건 반전" and only_logs(text, number)):
                mutants.append(Mutant(path, number, made[0], text[number - 1].strip(), made[1].strip()))
    return mutants


def pick(mutants: list[Mutant], limit: int) -> list[Mutant]:
    """상한을 넘으면 파일마다 돌아가며 고른다. 앞 파일이 상한을 다 쓰지 않게 한다."""
    groups: dict[str, list[Mutant]] = {}
    for mutant in mutants:
        groups.setdefault(mutant.path, []).append(mutant)
    chosen, queues = [], list(groups.values())
    while queues and len(chosen) < limit:
        chosen += [queue.pop(0) for queue in queues][: limit - len(chosen)]
        queues = [queue for queue in queues if queue]
    return sorted(chosen, key=lambda m: (m.path, m.line))


class Backend:
    def __init__(self, worktree: Path, java_home: Path, mysql: bool, timeout: int):
        self.root, self.java, self.timeout = worktree, java_home / "bin", timeout
        self.controls: dict[str, bool] = {}
        self.guards: dict[str, threading.Lock] = {}
        self.lock = threading.Lock()
        self.env = {**os.environ, "JAVA_HOME": str(java_home)}
        init = Path(__file__).resolve().parent / "classpath.init.gradle"
        done = subprocess.run(["./gradlew", "--init-script", str(init), "aiVerifyClasspath", "--console=plain", "-q"],
                              cwd=worktree / "backend", env=self.env, capture_output=True, text=True)
        if done.returncode != 0:
            raise common.VerifyError(f"backend 컴파일 실패:\n{done.stderr[-2000:]}")
        self.paths = json.loads((worktree / "backend/build/ai-verify-classpath.json").read_text())
        self.tests = {}
        for path in sorted((worktree / TEST).rglob("*.java")):
            text = path.read_text(encoding="utf-8")
            tags = re.findall(r'@Tag\("(\w+)"\)', text)
            if "@Test" not in text and "@ParameterizedTest" not in text or any(t in SLOW_TAGS for t in tags):
                continue
            if MYSQL_TAG in tags and not mysql:
                continue
            self.tests[path.relative_to(worktree / TEST).with_suffix("").as_posix().replace("/", ".")] = text

    def related(self, path: str) -> list[str]:
        name = Path(path).stem
        return [test for test, text in self.tests.items() if re.search(rf"\b{name}\b", text)]

    def fast(self) -> list[str]:
        """Docker 없이 도는 테스트."""
        return [test for test, text in self.tests.items() if f'@Tag("{MYSQL_TAG}")' not in text]

    def compile(self, path: str, text: str, out: Path) -> bool:
        source = out / "src" / Path(path).name
        source.parent.mkdir(parents=True)
        source.write_text(text, encoding="utf-8")
        classes = self.root / "backend/build/classes/java/main"
        done = subprocess.run(
            [self.java / "javac", "-parameters", "-proc:full", "-nowarn", "-d", out / "classes",
             "-cp", os.pathsep.join([str(classes), *self.paths["compile"]]),
             "-processorpath", os.pathsep.join(self.paths["processors"]), source],
            env=self.env, capture_output=True, text=True)
        return done.returncode == 0

    def run(self, tests: list[str], override: Path | None = None) -> tuple[str, str]:
        """(결과, 처음 실패한 테스트). 바꾼 클래스를 classpath 앞에 두어 원래 클래스를 가린다."""
        cp = ([str(override)] if override else []) + self.paths["runtime"]
        with tempfile.NamedTemporaryFile("w", suffix=".args", delete=False) as args:
            args.write("-cp\n" + os.pathsep.join(cp) + "\n")
        command = [self.java / "java", "-Xmx2g", f"@{args.name}", "org.junit.platform.console.ConsoleLauncher",
                   "execute", "--disable-banner", "--details=summary", "--disable-ansi-colors", "--fail-fast",
                   *[f"--select-class={test}" for test in tests]]
        try:
            done = subprocess.run(command, cwd=self.root / "backend", env=self.env, capture_output=True, text=True,
                                  errors="replace", timeout=self.timeout)
        except subprocess.TimeoutExpired:
            return TIMEOUT, ""
        finally:
            os.unlink(args.name)
        if done.returncode == 0:
            return SURVIVED, ""
        if done.returncode != 1:  # 1은 테스트 실패다. 나머지는 실행기 오류라 결함을 잡은 것으로 세지 않는다
            raise common.VerifyError(f"테스트 실행기 오류 {done.returncode}: {done.stderr[-1500:]}")
        failed = re.search(r"className = '([\w.]+)", done.stdout)
        return (KILLED, failed[1]) if failed else (UNSURE, "")

    def stable(self, test: str) -> bool:
        """원래 코드에서 여러 번 돌려 늘 통과하는가. 테스트마다 한 번만 확인한다."""
        with self.lock:
            guard = self.guards.setdefault(test, threading.Lock())
        with guard:
            if test not in self.controls:
                self.controls[test] = all(self.run([test])[0] == SURVIVED for _ in range(CONTROL_RUNS))
        return self.controls[test]

    def settle(self, tests: list[str]) -> tuple[list[str], list[str]]:
        """결함 없이 돌려 (믿을 수 있는 테스트, 간헐 실패 테스트)로 나눈다. 따로 돌려도 실패하면 오류다."""
        tests, flaky = list(tests), []
        while tests:
            status, failed = self.run(tests)
            if status == SURVIVED:
                break
            if failed not in tests or self.run([failed])[0] != SURVIVED or len(flaky) >= MAX_FLAKY:
                raise common.VerifyError(f"결함을 넣기 전에 테스트가 통과하지 않는다: {status} {failed}")
            tests.remove(failed)
            flaky.append(failed)
        return tests, flaky


def progress(text: str) -> None:
    print(f"mutants: {text}", file=sys.stderr, flush=True)


def judge(backend: Backend, mutant: Mutant, sources: dict[str, str], tests: list[str]) -> None:
    if not tests:
        return
    lines = sources[mutant.path].splitlines()
    original = lines[mutant.line - 1]
    indent = original[: len(original) - len(original.lstrip())]
    lines[mutant.line - 1] = indent + mutant.after
    with tempfile.TemporaryDirectory() as tmp:
        out = Path(tmp)
        if not backend.compile(mutant.path, "\n".join(lines) + "\n", out):
            if not backend.compile(mutant.path, sources[mutant.path], out / "original"):
                raise common.VerifyError(f"원래 코드도 컴파일되지 않는다: {mutant.path}")
            mutant.status = INVALID
            return
        status, failed = backend.run(tests, out / "classes")
        while status == KILLED and failed in tests:
            # 간헐 실패를 결함을 잡은 것으로 세지 않는다. 원래 코드에서는 늘 통과하고 결함에서는 다시 실패해야 한다
            again = all(backend.run([failed], out / "classes")[0] == KILLED for _ in range(CONFIRM_RUNS))
            if again and backend.stable(failed):
                break
            tests = [t for t in tests if t != failed]
            status, failed = backend.run(tests, out / "classes") if tests else (NO_TEST, "")
        if status == KILLED and failed not in tests:  # 재확인하지 못한 실패는 잡은 것으로 세지 않는다
            status = UNSURE
        mutant.status, mutant.killed_by = status, failed
    progress(f"{Path(mutant.path).name}:{mutant.line} {mutant.operator} -> {mutant.status}")


def execute(project: Path, base: str, head: str, java_home: Path, limit: int, jobs: int, mysql: bool,
            timeout: int, full: bool) -> dict:
    base = common.git(project, "merge-base", base, head).strip()
    lines = changed_lines(project, base, head)
    sources = {path: common.git(project, "show", f"{head}:{path}") for path in lines}
    candidates = make_mutants(sources, lines)
    chosen = pick(candidates, limit)
    report = {"base": base, "head": common.git(project, "rev-parse", head).strip(),
              "candidates": len(candidates), "tested": len(chosen), "flaky": [], "mutants": [],
              "removed": removed_logic(project, base, head)}
    logic = {path: sum(is_logic(sources[path].splitlines()[n - 1]) for n in numbers) for path, numbers in lines.items()}
    report["logic"] = sum(logic.values())
    # 틀릴 수 있는 줄을 바꿨는데 결함을 하나도 넣지 못한 파일
    report["blind"] = sorted(path for path, count in logic.items() if count and path not in {m.path for m in chosen})
    if not chosen:
        return report
    started = time.monotonic()
    parent = Path(tempfile.mkdtemp(prefix="ai-verify-"))
    worktree = parent / "tree"
    common.git(project, "worktree", "add", "--detach", str(worktree), head)
    try:
        backend = Backend(worktree, java_home, mysql, timeout)
        related = {path: backend.related(path) for path in {m.path for m in chosen}}

        # 결함이 없을 때 이미 실패하는 테스트가 있으면 모든 결함을 잡은 것처럼 보인다
        def usable(tests: list[str]) -> list[str]:
            progress(f"결함 없이 테스트 클래스 {len(tests)}개를 돌린다")
            settled = list(pool.map(backend.settle, [tests[i::jobs] for i in range(jobs)]))
            report["flaky"] += [test for _, dropped in settled for test in dropped]
            return [test for kept, _ in settled for test in kept]

        def judge_all(mutants: list[Mutant], tests_of) -> None:
            for task in [pool.submit(judge, backend, m, sources, tests_of(m)) for m in mutants]:
                task.result()

        with concurrent.futures.ThreadPoolExecutor(jobs) as pool:
            stable = set(usable(sorted({t for tests in related.values() for t in tests})))
            for mutant in chosen:
                mutant.tests = [t for t in related[mutant.path] if t in stable]
                mutant.status = NO_TEST
            judge_all([m for m in chosen if m.tests], lambda m: m.tests)
            again = [m for m in chosen if m.status in (SURVIVED, NO_TEST)]
            if full and again:  # 이름으로 고른 테스트가 놓친 결함을 다른 테스트가 잡을 수 있다
                progress(f"놓친 결함 {len(again)}개를 나머지 테스트로 다시 확인한다")
                fast = set(backend.fast())
                rest = usable([t for t in sorted(fast) if t not in stable and t not in report["flaky"]])
                judge_all(again, lambda m: [t for t in [*rest, *stable] if t not in m.tests and t in fast])
    finally:
        common.git(project, "worktree", "remove", "--force", str(worktree), check=False)
        shutil.rmtree(parent, ignore_errors=True)
    report["flaky"] += sorted(test for test, stable in backend.controls.items() if not stable)
    report["seconds"] = round(time.monotonic() - started)
    report["mutants"] = [asdict(m) for m in chosen]
    valid = {m.path for m in chosen if m.status != INVALID}
    report["blind"] = sorted(path for path, count in logic.items() if count and path not in valid)
    return report


def markdown(report: dict) -> str:
    count = lambda *statuses: sum(m["status"] in statuses for m in report["mutants"])  # noqa: E731
    valid = len(report["mutants"]) - count(INVALID)
    lines = [f"- 넣은 결함: {valid}개 (만들 수 있는 결함 {report['candidates']}개, 대입이나 호출이 있는 바뀐 줄 {report['logic']}줄)",
             f"- 테스트가 잡은 결함: {count(KILLED)}개",
             f"- 테스트가 놓친 결함: {count(SURVIVED, NO_TEST)}개"]
    if count(INVALID):
        lines.append(f"- 컴파일되지 않아 뺀 결함: {count(INVALID)}개")
    if count(TIMEOUT, UNSURE):
        lines.append(f"- 시간 초과나 실행기 오류로 판단하지 못한 결함: {count(TIMEOUT, UNSURE)}개")
    for key, label in (("blind", "결함을 넣지 못한 파일"), ("removed", "코드를 지우기만 한 곳이 있는 파일")):
        if report[key]:
            lines.append(f"- {label}: {', '.join(f'`{Path(path).name}`' for path in report[key])}")
    if report["flaky"]:
        names = ", ".join(f"`{test.rsplit('.')[-1]}`" for test in report["flaky"])
        lines.append(f"- 간헐 실패라 근거로 쓰지 않은 테스트: {names}")
    missed = [m for m in report["mutants"] if m["status"] in (SURVIVED, NO_TEST)]
    if missed:
        lines += ["", "| 위치 | 넣은 결함 | 원래 코드 |", "| --- | --- | --- |"]
        for m in missed:
            code = m["before"].replace("|", "\\|")
            lines.append(f"| `{Path(m['path']).name}:{m['line']}` | {m['operator']} | `{code}` |")
    return "\n".join(lines) + "\n"


def main(argv: list[str] | None = None) -> int:
    common.setup_streams()
    parser = argparse.ArgumentParser(description="바뀐 backend 줄에 결함을 넣어 테스트가 잡는지 본다")
    parser.add_argument("--base", default="origin/main")
    parser.add_argument("--head", default="HEAD")
    parser.add_argument("--java-home", type=Path, default=os.environ.get("JAVA_HOME"))
    parser.add_argument("--limit", type=int, default=40, help="넣을 결함 수 상한")
    parser.add_argument("--jobs", type=int, default=3)
    parser.add_argument("--timeout", type=int, default=900, help="결함 하나의 테스트 시간 상한(초)")
    parser.add_argument("--no-mysql", action="store_true", help="Docker가 없을 때 mysql 태그 테스트를 뺀다")
    parser.add_argument("--related-only", action="store_true", help="놓친 결함을 전체 테스트로 다시 확인하지 않는다")
    parser.add_argument("--out", type=Path, help="JSON 결과 파일")
    args = parser.parse_args(argv)
    if not args.java_home:
        print("mutants: --java-home이나 JAVA_HOME이 필요하다", file=sys.stderr)
        return 2
    try:
        report = execute(common.repo_root(Path.cwd()), args.base, args.head, Path(args.java_home), args.limit,
                         args.jobs, not args.no_mysql, args.timeout, not args.related_only)
    except common.VerifyError as exc:
        print(f"mutants: {exc}", file=sys.stderr)
        return 2
    if args.out:
        args.out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(markdown(report), end="")
    return int(any(m["status"] in (SURVIVED, NO_TEST) for m in report["mutants"]))


if __name__ == "__main__":
    sys.exit(main())
