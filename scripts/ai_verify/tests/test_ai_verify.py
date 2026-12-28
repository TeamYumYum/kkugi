"""ai_verify 회귀 테스트. 검증기가 놓쳤거나 잘못 경고한 사례를 cases.json에 더한다."""

import json
import subprocess
import sys
import threading
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / "scripts/ai_verify"))
import claims  # noqa: E402
import gate  # noqa: E402
import mutants  # noqa: E402
import recall  # noqa: E402

CASES = json.loads((Path(__file__).parent / "cases.json").read_text(encoding="utf-8"))
REVIEW = """# 리뷰
## 7. 처리
| # | 결함 | 심각도 | 발견 | 처리 | 근거 |
| --- | --- | --- | --- | --- | --- |
| U1 | 가 | 낮음 | R1 F1, R2 F1 | 채택 | - |
| U2 | 나 | 중간 | R2 F2 | 기각 | - |
"""


def git(repo, *args):
    subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@example.invalid", *args], cwd=repo, check=True,
                   capture_output=True)


@pytest.fixture(scope="module")
def repo(tmp_path_factory):
    """하네스 규칙은 이 저장소 것을 쓰고, 변경은 작은 가짜 PR로 만든다."""
    path = tmp_path_factory.mktemp("repo")
    for name in ("harness.json", "AGENTS.md", ".harness/mr-lint/mr_lint.py", ".claude/hooks/harness_common.py",
                 ".harness/metrics"):
        source, target = ROOT / name, path / name
        for file in source.glob("*.py") if source.is_dir() else [source]:
            to = target / file.name if source.is_dir() else target
            to.parent.mkdir(parents=True, exist_ok=True)
            to.write_bytes(file.read_bytes())
    git(path, "init", "-q", "-b", "main")
    git(path, "add", "-A")
    git(path, "commit", "-qm", "base")
    git(path, "tag", "base")
    for name, text in {
        "backend/src/main/java/com/ssafy/kkugi/domain/meal/application/Foo.java": "class Foo {}\n",
        "backend/src/test/java/com/ssafy/kkugi/FooTest.java": "class FooTest { void saves() {} }\n",
        "backend/src/main/resources/db/migration/V1__x.sql": "select 1;\n",
        "contracts/openapi.json": "{}\n",
        "docs/reviews/S15P31E101-1.md": REVIEW,
    }.items():
        (path / name).parent.mkdir(parents=True, exist_ok=True)
        (path / name).write_text(text, encoding="utf-8")
    git(path, "add", "-A")
    git(path, "commit", "-qm", "change")
    git(path, "tag", "with-review")
    git(path, "rm", "-q", "docs/reviews/S15P31E101-1.md")
    git(path, "commit", "-qm", "no review")
    git(path, "tag", "without-review")
    return path


@pytest.mark.parametrize("case", CASES["claims"], ids=lambda case: case["name"])
def test_claims(repo, case):
    found = claims.check(repo, case["body"], "base", case.get("head", "with-review"))
    assert sorted({f.rule for f in found if f.level == claims.FALSE}) == sorted(case["rules"])


@pytest.mark.parametrize("case", CASES["mutants"], ids=lambda case: case["line"].strip()[:40])
def test_mutate_line(case):
    made = mutants.mutate_line(case["line"], case.get("previous", "}"))
    assert (made and [made[0], made[1].strip()]) == case["expect"]


def test_condition_that_only_logs_is_skipped():
    logs = ["if (a > 0) {", '    log.warn("a={}",', "            a);", "} else {", '    log.info("b");', "}", "return a;"]
    acts = ["if (a > 0) {", '    log.warn("a");', "    save(a);", "}"]
    made = [mutants.make_mutants({"A.java": "\n".join(text)}, {"A.java": [1]}) for text in (logs, acts)]
    assert [len(m) for m in made] == [0, 1]


def test_test_count_uses_junit(tmp_path):
    (tmp_path / "TEST-a.xml").write_text('<testsuite tests="7"/>')
    assert claims.check_test_count("- 결과: `test` 5건 -> 7건", tmp_path) == []
    assert claims.check_test_count("- 결과: `test` 8건이 통과", tmp_path)[0].level == claims.FALSE
    assert claims.check_test_count("- 결과: `test` 8건이 통과", None)[0].level == claims.UNKNOWN


def test_pick_spreads_over_files():
    made = [mutants.Mutant(path, line, "x", "", "") for path in "ab" for line in range(5)]
    assert [m.path for m in mutants.pick(made, 4)] == ["a", "a", "b", "b"]


def test_recall_estimate():
    # 20개 중 R1이 12개, R2가 10개, 둘 다 6개를 찾으면 전체는 약 19.4개다
    result = recall.estimate(6, 6, 4)
    assert result["union"] == 16
    assert result["total"] == pytest.approx(13 * 11 / 7 - 1)


def report(*statuses, candidates=None):
    return {"tested": len(statuses), "candidates": candidates or len(statuses), "mutants": [{"status": s} for s in statuses]}


@pytest.mark.parametrize("changes", [
    {"tier": "strict"}, {"protected": 1}, {"lines": 401}, {"mutation": None}, {"junit": False},
    {"mutation": report(mutants.KILLED, mutants.SURVIVED)}, {"mutation": report(mutants.NO_TEST)},
    {"mutation": report(mutants.KILLED, candidates=9)}, {"mutation": report()},
    {"mutation": report(mutants.KILLED, mutants.TIMEOUT)},
    {"findings": [claims.Finding("test-count", claims.UNKNOWN, "대조하지 못했다")]},
])
def test_anything_unverified_needs_a_person(changes):
    clean = dict(tier="standard", protected=0, lines=10, findings=[], mutation=report(mutants.KILLED),
                 backend_changed=True, junit=True)
    assert gate.decide(**clean) == []
    assert gate.decide(**{**clean, **changes})


class FakeBackend(mutants.Backend):
    """`Real`은 결함 코드에서만 실패하고, `Flaky`는 코드와 상관없이 세 번에 한 번 통과한다."""

    def __init__(self, catches):
        self.controls, self.guards, self.lock, self.calls, self.catches = {}, {}, threading.Lock(), 0, catches

    def compile(self, path, text, out):
        return True

    def run(self, tests, override=None):
        for test in tests:
            if test == "Flaky":
                self.calls += 1
                if self.calls % 3:
                    return mutants.KILLED, test
            if test == "Real" and override and self.catches:
                return mutants.KILLED, test
        return mutants.SURVIVED, ""


@pytest.mark.parametrize("catches, expect", [(True, mutants.KILLED), (False, mutants.SURVIVED)])
def test_flaky_failure_is_not_a_kill(catches, expect):
    mutant = mutants.Mutant("A.java", 1, "x", "a();", ";")
    mutants.judge(FakeBackend(catches), mutant, {"A.java": "a();"}, ["Flaky", "Real"])
    assert (mutant.status, mutant.killed_by) == (expect, "Real" if catches else "")
