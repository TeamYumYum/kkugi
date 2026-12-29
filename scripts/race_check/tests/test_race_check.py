"""python -m pytest scripts/race_check/tests -q"""
import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import targets  # noqa: E402
import verify  # noqa: E402

ASSERT = "org.opentest4j.AssertionFailedError"


def case(name, failure=None, skipped=False):
    return {"name": name, "failure": failure, "skipped": skipped, "message": []}


@pytest.mark.parametrize("cases, expected", [
    ([case("혼자_a()"), case("겹쳐_a() 1"), case("겹쳐_a() 2")], verify.NOT_SEEN),
    ([case("혼자_a()"), case("겹쳐_a() 1"), case("겹쳐_a() 2", ASSERT)], verify.CONFIRMED),
    # 차례로 해도 틀리면 동시성 버그가 아니다
    ([case("혼자_a()", ASSERT), case("겹쳐_a()", ASSERT)], verify.UNKNOWN),
    # 준비 코드가 깨진 것을 버그로 세지 않는다
    ([case("혼자_a()"), case("겹쳐_a()", "java.lang.NullPointerException")], verify.UNKNOWN),
    ([case("혼자_a()"), case("겹쳐_a() 1", ASSERT), case("겹쳐_a() 2", "java.lang.IllegalStateException")], verify.UNKNOWN),
    ([case("혼자_a()"), case("겹쳐_a()", skipped=True)], verify.UNKNOWN),
    ([case("혼자_a()")], verify.UNKNOWN),
    ([case("겹쳐_a()")], verify.UNKNOWN),
    ([case("혼자_a()"), case("겹쳐_a()"), case("repetition 1 of 3")], verify.UNKNOWN),
])
def test_판정(cases, expected):
    assert verify.judge(cases)[0] == expected


@pytest.mark.parametrize("normal, unlocked, expected", [
    (verify.NOT_SEEN, None, verify.NOT_SEEN),
    (verify.NOT_SEEN, verify.CONFIRMED, verify.GUARDED),
    # 잠금을 지워도 안 보이면 테스트가 버그를 볼 수 있다는 증거가 없다
    (verify.NOT_SEEN, verify.NOT_SEEN, verify.UNKNOWN),
    (verify.NOT_SEEN, verify.UNKNOWN, verify.UNKNOWN),
    (verify.CONFIRMED, None, verify.CONFIRMED),
])
def test_잠금을_지운_사본과_합친_판정(normal, unlocked, expected):
    assert verify.combine((normal, ""), unlocked and (unlocked, ""))[0] == expected


def test_junit_결과를_읽는다(tmp_path):
    (tmp_path / "TEST-x.xml").write_text(
        '<testsuite><testcase name="혼자_a()"/><testcase name="겹쳐_a() 1">'
        f'<failure message="expected: 1&#10;but was: 2" type="{ASSERT}"/></testcase>'
        '<testcase name="겹쳐_a() 2"><skipped/></testcase></testsuite>', encoding="utf-8")
    alone, failed, skipped = verify.read_cases(tmp_path)
    assert alone["failure"] is None and not alone["skipped"]
    assert failed["failure"] == ASSERT and failed["message"] == ["expected: 1"]
    assert skipped["skipped"]


def test_잠금은_사본에서만_지운다(tmp_path):
    source = tmp_path / "R.java"
    source.write_text("a\n@Lock(LockModeType.PESSIMISTIC_WRITE)\n", encoding="utf-8")
    copy = verify.without_lock(tmp_path, "R.java:2")
    assert "LockModeType.NONE" in (copy / "repo/R.java").read_text(encoding="utf-8")
    assert "PESSIMISTIC_WRITE" in source.read_text(encoding="utf-8")
    for wrong in ("R.java:1", "R.java:9", "R.java:0", "../R.java:2", "R.java"):
        with pytest.raises(SystemExit):
            verify.without_lock(tmp_path, wrong)


def test_절대_경로를_줘도_원본은_바뀌지_않는다(tmp_path):
    source = tmp_path / "R.java"
    source.write_text("@Lock(LockModeType.PESSIMISTIC_WRITE)\n", encoding="utf-8")
    copy = verify.without_lock(tmp_path, f"{source}:1")
    assert "PESSIMISTIC_WRITE" in source.read_text(encoding="utf-8")
    assert "NONE" in (copy / "repo/R.java").read_text(encoding="utf-8")


def test_조건부_갱신과_마이그레이션을_본다():
    diff = """--- a/P.java
+++ b/P.java
@@ -22 +21,0 @@
-                    + " and p.balance > 0")
--- a/V1.sql
+++ b/V1.sql
@@ -3,2 +2,0 @@
--- unique 주석
-    CONSTRAINT uk_a UNIQUE (a),
"""
    assert [(t["kind"], t["path"], t["line"]) for t in targets.scan(diff)] == [
        ("조건부 갱신", "P.java", 22), ("유일 제약", "V1.sql", 4)]


def test_지운_장치를_맨_앞에_둔다():
    diff = """--- a/A.java
+++ b/A.java
@@ -10,2 +10,3 @@ class A {
-    @Lock(LockModeType.PESSIMISTIC_WRITE)
-    int plain;
+    // repository.save(x) 주석은 뺀다
+    repository.save(x);
+    @Version
"""
    found = [(t["kind"], t["removed"], t["line"]) for t in targets.scan(diff)]
    assert found == [("행 잠금", True, 10), ("버전 비교", False, 12), ("저장", False, 11)]
