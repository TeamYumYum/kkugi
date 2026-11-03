from __future__ import annotations

import json
import subprocess

import pytest

from guard import blocklist, rules
from guard.exit_codes import INPUT_REJECTED, RULES_SHA_MISMATCH, GuardError
from guard.ledger import Ledger
from guard.tests.conftest import base_rules, fp, write_json


def _git(cwd, *args):
    return subprocess.run(["git", "-c", "user.name=guard-test", "-c", "user.email=guard@test", "-C", str(cwd), *args],
                          check=True, capture_output=True, text=True).stdout.strip()


def test_sha_mismatch(tmp_path):
    """T10: 커밋된 규칙 파일과 SHA가 다른 작업 파일은 코드 3이고, 원장에 기대 SHA 출처(커밋 SHA)가 남는다."""
    repo = tmp_path / "repo"
    repo.mkdir()
    _git(repo, "init", "-q")
    path = repo / "ml" / "guard" / "g2-rules.json"
    path.parent.mkdir(parents=True)
    write_json(path, base_rules())
    _git(repo, "add", ".")
    _git(repo, "commit", "-q", "-m", "rules v1")
    commit = _git(repo, "rev-parse", "HEAD")

    info = rules.check(path)
    assert info["rules_commit"] == commit and info["rules_sha"] == rules.sha256_file(path)

    expected = rules.sha256_file(path)
    doc = json.loads(path.read_text(encoding="utf-8"))
    doc["judgement"]["improvement"]["guard_max_drop_permille"] = 6
    path.write_text(json.dumps(doc, ensure_ascii=False), encoding="utf-8")
    ledger = Ledger(tmp_path / "ledger.jsonl")
    with pytest.raises(GuardError) as e:
        rules.check(path, ledger=ledger)
    assert e.value.code == RULES_SHA_MISMATCH
    row = ledger.rows()[-1]
    assert row["stage"] == "rules_check" and row["exit_code"] == RULES_SHA_MISMATCH
    assert row["expected_rules_sha"] == expected and row["rules_commit"] == commit
    assert row["rules_sha"] == rules.sha256_file(path)

    # 결과를 본 뒤 version을 올리지 않고 로컬에서 다시 커밋해도, 이력에 다른 v1이 있으므로 코드 3이다(U3, R1 F3).
    _git(repo, "commit", "-q", "-am", "loosen v1 after results")
    with pytest.raises(GuardError) as e:
        rules.check(path, ledger=ledger)
    assert e.value.code == RULES_SHA_MISMATCH
    assert ledger.rows()[-1]["rules_commit"] == _git(repo, "rev-parse", "HEAD")


def test_schema(tmp_path, block_env):
    """T38: 모르는 키, 빠진 필수 키, 빈 슬롯을 쓰는 도구 호출은 모두 코드 2다."""
    rules.load()  # 커밋할 현재 규칙 파일 자체는 스키마를 통과한다.

    unknown = {**base_rules(), "extra": 1}
    missing = base_rules()
    del missing["stops"]
    for i, doc in enumerate((unknown, missing)):
        path = tmp_path / f"r{i}.json"
        write_json(path, doc)
        with pytest.raises(GuardError) as e:
            rules.load(path)
        assert e.value.code == INPUT_REJECTED

    for slot in ("w10", "crop_rule", "sim_table"):
        with pytest.raises(GuardError) as e:
            rules.require(base_rules(), slot)
        assert e.value.code == INPUT_REJECTED

    block_env["rules"]["d6"]["extract_sha256"] = None
    manifest = block_env["tmp"] / "in" / "candidates.json"
    write_json(manifest, {"bundles": [{"bundle_id": "b", "members": [{**fp("b", 1), "stem": "b"}]}]})
    p = block_env["paths"]
    with pytest.raises(GuardError) as e:
        blocklist.run(manifest, p["dev"], p["d6"], p["near"], block_env["cross"], block_env["tmp"] / "out.json", block_env["tmp"] / "kept.json",
                      block_env["rules"], "r" * 64)
    assert e.value.code == INPUT_REJECTED
    assert not (block_env["tmp"] / "out.json").exists()


def _repo_with_v1(tmp_path, name):
    repo = tmp_path / name
    repo.mkdir()
    _git(repo, "init", "-q")
    path = repo / "ml" / "g2-rules.json"
    v1_sha = write_json(path, base_rules())
    _git(repo, "add", ".")
    _git(repo, "commit", "-q", "-m", "v1")
    return repo, path, v1_sha


def test_version_chain(tmp_path):
    """T39: 실행 경로(`rules.check`)에서 v2의 supersedes가 커밋된 v1 SHA와 다르면 코드 3이다(U3, R2 P4).

    supersedes가 맞으면 통과한다. 원장에 이미 쓰인 규칙 SHA가 현재 버전 사슬에 없어도 코드 3이다.
    """
    repo, path, v1_sha = _repo_with_v1(tmp_path, "forged")
    v2 = base_rules()
    v2.update(version=2, supersedes="0" * 64)
    v2["judgement"]["improvement"]["guard_max_drop_permille"] = 50
    rules.validate(v2)
    write_json(path, v2)
    _git(repo, "commit", "-q", "-am", "v2 with forged supersedes")
    with pytest.raises(GuardError) as e:
        rules.check(path)
    assert e.value.code == RULES_SHA_MISMATCH

    repo, path, v1_sha = _repo_with_v1(tmp_path, "chained")
    ledger = Ledger(tmp_path / "ledger.jsonl")
    ledger.append({"run_id": "s1", "stage": "block_check", "rules_sha": v1_sha, "exit_code": 0})
    assert rules.check(path, ledger=ledger)["rules_sha"] == v1_sha
    v2["supersedes"] = v1_sha
    v2_sha = write_json(path, v2)
    _git(repo, "commit", "-q", "-am", "v2 chained")
    assert rules.check(path, ledger=ledger)["rules_sha"] == v2_sha  # 원장의 v1 SHA는 사슬 안에 있다.

    other = Ledger(tmp_path / "other.jsonl")
    other.append({"run_id": "x", "stage": "block_check", "rules_sha": "e" * 64, "exit_code": 0})
    with pytest.raises(GuardError) as e:
        rules.check(path, ledger=other)
    assert e.value.code == RULES_SHA_MISMATCH


def test_block_keys_projection():
    """480 T10: 차단 키가 아닌 항목만 다르면 투영 SHA가 같고, 차단 키 하나가 다르면 다르다. 상수는 필수 키 안에 있다."""
    a = base_rules()
    b = base_rules()
    b["diagnosis"]["p2_change_permille"] += 1
    b["gpu_budget"]["total_minutes"] += 60
    b.update(w10={"rule": "x"}, sim_table={"sha256": "a" * 64}, crop_rule={"rule": "y"})
    assert rules.block_keys_sha(a) == rules.block_keys_sha(b) and rules.block_keys_diff(a, b) == []
    c = base_rules()
    c["known_near"]["mode"] = "exclude_none"
    assert rules.block_keys_sha(a) != rules.block_keys_sha(c) and rules.block_keys_diff(a, c) == ["known_near"]
    assert set(rules.block_keys(a)) == {"fingerprint", "d6", "dev_block", "known_near", "block_policy", "stops.S1"}
    assert all(path[0] in rules.REQUIRED_KEYS and path[0] not in rules.LATE_SLOTS for path in rules.BLOCK_KEYS)


def test_check_returns_chain(tmp_path):
    """480 T11: `check`는 현재에서 v1까지 (SHA, 문서) 사슬을 돌려준다. 사슬이 끊긴 v3는 지금처럼 코드 3이다."""
    repo, path, v1_sha = _repo_with_v1(tmp_path, "repo")
    docs = {v1_sha: base_rules()}
    previous = v1_sha
    for version in (2, 3):
        doc = base_rules()
        doc.update(version=version, supersedes=previous)
        doc["selection"]["tie_permille"] = version
        previous = write_json(path, doc)
        docs[previous] = doc
        _git(repo, "commit", "-q", "-am", f"v{version}")
    chain = rules.check(path)["chain"]
    assert [sha for sha, _ in chain] == [previous, *[s for s in docs if s != previous][::-1]]
    assert [doc["version"] for _, doc in chain] == [3, 2, 1]
    assert all(doc == docs[sha] for sha, doc in chain)

    broken = base_rules()
    broken.update(version=4, supersedes="0" * 64)
    write_json(path, broken)
    _git(repo, "commit", "-q", "-am", "v4 broken")
    with pytest.raises(GuardError) as e:
        rules.check(path)
    assert e.value.code == RULES_SHA_MISMATCH
