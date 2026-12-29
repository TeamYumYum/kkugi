"""ai_verify 회귀 테스트. 검증기가 놓쳤거나 잘못 경고한 사례를 cases.json에 더한다."""

import json
import subprocess
import sys
import threading
from dataclasses import replace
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
                 ".harness/metrics", ".gitignore"):
        source, target = ROOT / name, path / name
        for file in source.glob("*.py") if source.is_dir() else [source]:
            to = target / file.name if source.is_dir() else target
            to.parent.mkdir(parents=True, exist_ok=True)
            to.write_bytes(file.read_bytes())
    old = path / "backend/src/test/java/com/ssafy/kkugi/OldTest.java"
    old.parent.mkdir(parents=True)
    old.write_text("@SpringBootTest class OldTest { @Test void a() { assertThat(1); } }\n", encoding="utf-8")
    (path / ".gitignore").write_text("dist/\n", encoding="utf-8")
    git(path, "init", "-q", "-b", "main")
    git(path, "add", "-A")
    git(path, "commit", "-qm", "base")
    git(path, "tag", "base")
    for name, text in {
        "backend/src/main/java/com/ssafy/kkugi/domain/meal/application/Foo.java": "class Foo {}\n",
        "backend/src/test/java/com/ssafy/kkugi/FooTest.java": "@SpringBootTest class FooTest { void saves() { verify(a); } class WhenEmpty {} }\n",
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
    git(path, "checkout", "-q", "base")
    git(path, "rm", "-q", "backend/src/test/java/com/ssafy/kkugi/OldTest.java")
    git(path, "commit", "-qm", "delete test")
    git(path, "tag", "deleted-test")
    git(path, "checkout", "-q", "base")
    (path / "web/src").mkdir(parents=True)
    (path / "web/src/a.ts").write_text("export const a = 1;\n", encoding="utf-8")
    git(path, "add", "-A")
    git(path, "commit", "-qm", "web only")
    git(path, "tag", "web-only")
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


def junit(path, **counts):
    path.mkdir(exist_ok=True)
    (path / "TEST-a.xml").write_text("<testsuite " + " ".join(f'{k}="{v}"' for k, v in counts.items()) + "/>")
    return path


@pytest.mark.parametrize("text, counts, levels", [
    ("`test` 5건 -> 7건", {"tests": 7}, []),
    ("`test` 8건이 통과", {"tests": 7}, [claims.FALSE]),
    ("`test` 8건이 통과", None, [claims.UNKNOWN]),
    ("`test` 3건을 더했다. 전체 테스트 7건 통과", {"tests": 7}, []),
    ("`test` 7건 통과. 전체 테스트 9999건 통과", {"tests": 7}, [claims.FALSE]),
    ("backend 테스트 2,275건 통과", {"tests": 7}, [claims.UNKNOWN]),
    ("`mysqlTest` 60건 통과", {"tests": 7}, [claims.UNKNOWN]),
    ("`test` 7건이 모두 통과", {"tests": 7, "failures": 5, "errors": 1}, [claims.FALSE]),
    ("`test` 7건 중 1건 실패", {"tests": 7, "failures": 1}, []),
    # PR 13, 22: 알아보지 못해 확인 불가도 내지 않고 지나친 표기
    ("`test` 7건과 `mysqlTest` 74건이 실패 없이 끝났습니다", {"tests": 7}, [claims.UNKNOWN]),
    ("backend 2,449건이 모두 통과했습니다", {"tests": 7}, [claims.FALSE]),
    ("웹 168건과 MySQL 80건, backend 7건이 모두 통과했습니다", {"tests": 7}, [claims.UNKNOWN] * 2),
    ("backend 3건을 고쳤다. 모두 통과했다", {"tests": 7}, []),
    ("backend 3건을 고쳐 모두 통과했다", {"tests": 7}, []),
    # 리뷰 F1: "실패 없이"를 실패를 밝힌 것으로 읽었다
    ("`test` 7건이 실패 없이 끝났습니다", {"tests": 7, "failures": 5}, [claims.FALSE]),
    ("backend 7건이 실패 없이 모두 통과했습니다", {"tests": 7, "failures": 5}, [claims.FALSE]),
    # 리뷰 F2, F7, F8: 전체 건수가 아닌 숫자와 놓치던 표기
    ("backend 2건 추가했고 모두 통과했습니다", {"tests": 7}, []),
    ("backend 5건 → 7건 모두 통과", {"tests": 7}, []),
    ("새 backend 2건이 통과했습니다", {"tests": 7}, []),
    ("backend 2건은 새로 만든 테스트이고 통과했습니다", {"tests": 7}, []),
    ("`test` 9건(실패 0건)", {"tests": 7}, [claims.FALSE]),
    ("backend: 9건 성공", {"tests": 7}, [claims.FALSE]),
    ("openai 3건이 통과", {"tests": 7}, []),
])
def test_test_count_uses_junit(tmp_path, text, counts, levels):
    found = claims.check_test_count(text, junit(tmp_path / "test", **counts) if counts else None)
    assert [f.level for f in found] == levels


def test_neighbours_reach_tests_of_the_calling_class(tmp_path):
    """PR 19: 공개되지 않은 `Writer`의 테스트는 그것을 부르는 `Service`의 이름만 적는다."""
    main, test = tmp_path / mutants.MAIN, tmp_path / mutants.TEST
    for root, name, text in (
        (main, "Writer", "class Writer {}"), (main, "Service", "class Service { Writer writer; }"),
        (main, "Far", "class Far { Service service; }"), (test, "ServiceIT", '@Tag("mysql") class ServiceIT { @Test Service s; }'),
        (test, "WriterTest", "class WriterTest { @Test Writer w; Service s; }"), (test, "FarTest", "class FarTest { @Test Far f; }"),
    ):
        root.mkdir(parents=True, exist_ok=True)
        (root / f"{name}.java").write_text(text)
    backend = FakeBackend(True)
    backend.root, backend.tests = tmp_path, mutants.read_tests(tmp_path, mysql=True)
    assert backend.related(mutants.MAIN + "Writer.java") == ["WriterTest"]
    assert backend.neighbours(mutants.MAIN + "Writer.java") == ["ServiceIT"]


def test_related_reads_the_test_name_and_its_fixture(tmp_path):
    """PR 19: `EraserTest`와 상위 클래스가 `Eraser`를 쥔 테스트를 빼먹어 잘못 경고했다."""
    root = tmp_path / mutants.TEST
    root.mkdir(parents=True)
    for name, text in (("EraserTest", "class EraserTest { @Test }"), ("Fixtures", "class Fixtures { Eraser eraser; }"),
                       ("LockTest", "class LockTest extends Fixtures { @Test }"), ("OtherTest", "class OtherTest { @Test }")):
        (root / f"{name}.java").write_text(text)
    backend = FakeBackend(True)
    backend.tests = mutants.read_tests(tmp_path, mysql=True)
    assert backend.related(mutants.MAIN + "Eraser.java") == ["EraserTest", "LockTest"]


def test_neighbours_include_tests_of_the_same_domain(tmp_path):
    """PR 22: 주소로만 부르는 `PaymentApiTest`를 빼먹어 웹훅 결함 네 개를 놓쳤다고 했다."""
    for root, name, text in ((mutants.MAIN, "domain/payment/web/Hook", "class Hook {}"),
                             (mutants.TEST, "domain/payment/ApiTest", "class ApiTest { @Test }"),
                             (mutants.TEST, "domain/meal/MealTest", "class MealTest { @Test }")):
        file = tmp_path / root / f"com/ssafy/kkugi/{name}.java"
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(text)
    backend = FakeBackend(True)
    backend.root, backend.tests = tmp_path, mutants.read_tests(tmp_path, mysql=True)
    found = backend.neighbours(mutants.MAIN + "com/ssafy/kkugi/domain/payment/web/Hook.java")
    assert found == ["com.ssafy.kkugi.domain.payment.ApiTest"]


def test_same_named_and_generic_tests_keep_their_own_text(tmp_path):
    """리뷰 F3, F9: 이름이 같은 테스트가 서로의 내용을 덮고, 제네릭 상한을 상위 클래스로 읽었다."""
    root = tmp_path / mutants.TEST
    for name, text in (("a/SameTest", "class SameTest { @Test Alpha a; }"), ("b/SameTest", '@Tag("x") class SameTest { @Test Beta b; }'),
                       ("a/Base", "class Base { Gamma g; }"), ("b/Base", "class Base { Delta d; }"),
                       ("a/GenTest", "class GenTest<T extends List<X>> extends Base { @Test }")):
        (root / name).parent.mkdir(parents=True, exist_ok=True)
        (root / f"{name}.java").write_text(text)
    tests = mutants.read_tests(tmp_path, mysql=True)
    assert list(tests) == ["a.GenTest", "a.SameTest"]
    assert "Alpha" in tests["a.SameTest"] and "Gamma" in tests["a.GenTest"]


def test_later_stage_does_not_hide_a_miss():
    """리뷰 F6: 뒤 단계가 시간을 넘기면 앞에서 놓친 결함이 시간 초과로 바뀌었다."""
    mutant = mutants.Mutant("A.java", 1, "x", "a();", ";", status=mutants.SURVIVED)
    backend = FakeBackend(True)
    backend.run = lambda tests, override=None: (mutants.TIMEOUT, "")
    mutants.judge(backend, mutant, {"A.java": "a();"}, ["Real"])
    assert mutant.status == mutants.SURVIVED


def test_skipped_cleanup_still_counts_as_a_changed_line():
    assert mutants.is_logic("        process.destroy();")


def test_experiments_are_not_run(tmp_path):
    """PR 22: 새로 생긴 `paymentExperiment` 태그를 몰라 서버를 24번 죽이는 실험을 결함마다 돌렸다."""
    root = tmp_path / mutants.TEST
    root.mkdir(parents=True)
    for name, tag in (("Plain", ""), ("Db", '@Tag("mysql") '), ("Crash", '@Tag("any-new-experiment") '), ("Const", "@Tag(Tags.EXPERIMENT) ")):
        (root / f"{name}Test.java").write_text(f"{tag}class {name}Test {{ @Test }}")
    assert list(mutants.read_tests(tmp_path, mysql=True)) == ["DbTest", "PlainTest"]
    assert list(mutants.read_tests(tmp_path, mysql=False)) == ["PlainTest"]


def test_pick_spreads_over_files():
    made = [mutants.Mutant(path, line, "x", "", "") for path in "ab" for line in range(5)]
    assert [m.path for m in mutants.pick(made, 4)] == ["a", "a", "b", "b"]


def test_recall_estimate():
    # 20개 중 R1이 12개, R2가 10개, 둘 다 6개를 찾으면 전체는 약 19.4개다
    result = recall.estimate(6, 6, 4)
    assert result["union"] == 16
    assert result["total"] == pytest.approx(13 * 11 / 7 - 1)


def report(*statuses, candidates=None, blind=(), removed=()):
    return {"tested": len(statuses), "candidates": candidates or len(statuses), "blind": list(blind),
            "removed": list(removed), "mutants": [{"status": s} for s in statuses]}


CLEAN = gate.Facts(tier="standard", lines=10, paths=[mutants.MAIN + "A.java"], review=True, junit=(7, 0),
                   mutation=report(mutants.KILLED))


@pytest.mark.parametrize("changes", [
    {"tier": "strict"}, {"protected": 1}, {"lines": 401}, {"mutation": None}, {"junit": None}, {"junit": (0, 0)},
    {"junit": (7, 1)}, {"review": False}, {"weakened": 1}, {"form": ["`## 검증` 절이 없다."]},
    {"paths": ["web/src/a.ts"]}, {"paths": ["ai/app/x.py"]}, {"paths": ["scripts/ai_verify/README.md"]},
    {"paths": [mutants.TEST + "ATest.java"], "tier": "lite", "junit": None},
    {"mutation": report(mutants.KILLED, mutants.SURVIVED)}, {"mutation": report(mutants.NO_TEST)},
    {"mutation": report(mutants.KILLED, candidates=9)}, {"mutation": report()},
    {"mutation": report(mutants.INVALID, mutants.INVALID)},
    {"mutation": report(mutants.KILLED, mutants.TIMEOUT)}, {"mutation": report(mutants.KILLED, mutants.UNSURE)},
    {"mutation": report(mutants.KILLED, blind=["B.java"])}, {"mutation": report(mutants.KILLED, removed=["B.java"])},
    {"findings": [claims.Finding("test-count", claims.UNKNOWN, "대조하지 못했다")]},
])
def test_anything_unverified_needs_a_person(changes):
    assert gate.decide(CLEAN) == []
    assert gate.decide(replace(CLEAN, **changes))


def test_documents_alone_can_be_a_candidate():
    assert gate.decide(gate.Facts(tier="lite", lines=10, paths=["docs/a.md"])) == []


@pytest.mark.parametrize("head, expect", [("deleted-test", "기존 테스트의 검증"), ("web-only", "확인하지 못하는 파일"),
                                          ("web-only", "[형식]")])
def test_evaluate_reads_the_repository(repo, head, expect):
    result = gate.evaluate(repo, "", "base", head, None, None)
    assert not result["candidate"]
    assert any(expect in reason for reason in result["reasons"])


def test_gate_input_errors(repo, tmp_path, monkeypatch):
    monkeypatch.chdir(repo)
    body, bad = tmp_path / "body.md", tmp_path / "m.json"
    body.write_text("", encoding="utf-8")
    bad.write_text("{}", encoding="utf-8")
    (tmp_path / "TEST-a.xml").write_text("<broken")
    base = ["--body-file", str(body), "--base", "base", "--head", "web-only"]
    assert gate.main(["--body-file", str(body), "--base", "nope"]) == 2
    assert gate.main([*base, "--mutants", str(bad)]) == 2
    assert gate.main([*base, "--junit", str(tmp_path)]) == 2


def test_mutation_report_of_another_commit_is_rejected(repo):
    with pytest.raises(gate.common.VerifyError):
        gate.evaluate(repo, "", "base", "web-only", None, {**report(mutants.KILLED), "head": "x", "base": "y"})


def test_removed_code_is_reported(tmp_path):
    path = tmp_path / (mutants.MAIN + "A.java")
    path.parent.mkdir(parents=True)
    git(tmp_path, "init", "-q")
    for tag, text in (("a", "class A {\n    @Transactional\n    void a() {\n        save(1);\n    }\n}\n"),
                      ("b", "class A {\n    void a() {\n        save(2);\n    }\n}\n")):
        path.write_text(text, encoding="utf-8")
        git(tmp_path, "add", "-A")
        git(tmp_path, "commit", "-qm", tag)
        git(tmp_path, "tag", tag)
    assert mutants.removed_logic(tmp_path, "a", "b") == [mutants.MAIN + "A.java"]
    assert mutants.changed_lines(tmp_path, "a", "b") == {mutants.MAIN + "A.java": [3]}


@pytest.mark.parametrize("stdout, code, expect", [
    ("", 0, (mutants.SURVIVED, "")),
    ("MethodSource [className = 'a.FooTest', methodName", 1, (mutants.KILLED, "a.FooTest")),
    ("Error: Could not find or load main class", 1, (mutants.UNSURE, "")),
])
def test_runner_that_did_not_start_is_not_a_kill(tmp_path, stdout, code, expect):
    (tmp_path / "backend").mkdir()
    (tmp_path / "bin").mkdir()
    java = tmp_path / "bin/java"
    java.write_text(f'#!/bin/sh\necho "{stdout}"\nexit {code}\n')
    java.chmod(0o755)
    backend = FakeBackend(True)
    backend.root, backend.java, backend.timeout = tmp_path, tmp_path / "bin", 30
    backend.env, backend.paths = None, {"runtime": []}
    assert mutants.Backend.run(backend, ["a.FooTest"]) == expect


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
