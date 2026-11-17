from __future__ import annotations

import json
import threading

import pytest

from guard import g3_record
from guard.exit_codes import G3_INVALID, LEDGER_INTEGRITY, GuardError
from guard.ledger import Ledger
from guard.rules import sha256_file
from guard.tests.conftest import base_rules, write_json


def _rules(tmp_path):
    """D6 접근 원장을 테스트 임시 경로 하나로 고정한 규칙."""
    rules = base_rules()
    rules["d6"]["access_ledger"] = str(tmp_path / "ledger.jsonl")
    return rules


def _record(tmp_path, **override):
    files = {}
    for key in (*g3_record.ARTIFACTS, "approval"):
        p = tmp_path / "frozen" / f"{key}.bin"
        p.parent.mkdir(exist_ok=True)
        p.write_bytes(f"synthetic {key}".encode())
        files[key] = p
    doc = {"approver": "박시현", "approval_ref": str(files["approval"]), "approval_sha256": sha256_file(files["approval"]),
           "approved_at": "2026-12-01T10:00:00+09:00",
           "artifacts": {k: {"path": str(files[k]), "sha256": sha256_file(files[k])} for k in g3_record.ARTIFACTS}}
    doc.update(override)
    path = tmp_path / "g3.json"
    write_json(path, doc)
    return path, files


def test_missing_record(tmp_path):
    """T9: G3 동결 기록이 없으면 코드 6이고 D6 접근 횟수는 0이다."""
    ledger = Ledger(tmp_path / "ledger.jsonl")
    for record in (None, tmp_path / "absent.json"):
        with pytest.raises(GuardError) as e:
            g3_record.authorize_d6_eval(record, _rules(tmp_path), ledger, "w11")
        assert e.value.code == G3_INVALID
    assert ledger.d6_access_count() == 0


def test_forged_or_mismatched(tmp_path):
    """T25: 승인자 빈 값, AI 행위자, 모델 SHA 불일치는 모두 코드 6이다."""
    ledger = Ledger(tmp_path / "ledger.jsonl")
    cases = [{"approver": ""}, {"approver": "Claude"}, {"approver": "local_251bad97"}, {"approver": "gpt-5 assistant"}]
    for override in cases:
        path, _ = _record(tmp_path, **override)
        with pytest.raises(GuardError) as e:
            g3_record.authorize_d6_eval(path, _rules(tmp_path), ledger, "w11")
        assert e.value.code == G3_INVALID, override

    path, files = _record(tmp_path)
    files["model"].write_bytes(b"swapped model")
    with pytest.raises(GuardError) as e:
        g3_record.authorize_d6_eval(path, _rules(tmp_path), ledger, "w11")
    assert e.value.code == G3_INVALID
    assert ledger.d6_access_count() == 0



def test_detector_slot_required(tmp_path):
    """T1(745): 다중 음식 경로의 탐지기 모델이 기록에 없거나 SHA가 다르면 코드 6이고 D6 접근은 0이다."""
    ledger = Ledger(tmp_path / "ledger.jsonl")
    rules = _rules(tmp_path)
    assert "detector" in g3_record.ARTIFACTS

    path, files = _record(tmp_path)
    doc = json.loads(path.read_text(encoding="utf-8"))
    del doc["artifacts"]["detector"]
    write_json(path, doc)
    with pytest.raises(GuardError) as e:
        g3_record.authorize_d6_eval(path, rules, ledger, "w11")
    assert e.value.code == G3_INVALID
    assert "detector" in str(e.value)

    path, files = _record(tmp_path)
    files["detector"].write_bytes(b"swapped detector")
    with pytest.raises(GuardError) as e:
        g3_record.authorize_d6_eval(path, rules, ledger, "w11")
    assert e.value.code == G3_INVALID
    assert "detector" in str(e.value)

    assert ledger.d6_access_count() == 0
    assert not g3_record.anchor_path(ledger).exists()

def test_d6_once(tmp_path):
    """T26: 정상 기록으로 두 번 실행하면 첫 실행 뒤 접근 1, 두 번째는 코드 6이다.

    다른 원장 경로는 코드 6, 표지 뒤 원장 끝 행을 지우면 코드 10, 동시 승인은 하나만 통과한다(U2·U8, R2 P2·P3).
    """
    rules = _rules(tmp_path)
    path, _ = _record(tmp_path)

    # 정해진 경로가 아닌 원장은 거부한다.
    with pytest.raises(GuardError) as e:
        g3_record.authorize_d6_eval(path, rules, Ledger(tmp_path / "other" / "ledger.jsonl"), "w11")
    assert e.value.code == G3_INVALID

    ledger = Ledger(tmp_path / "ledger.jsonl")
    ledger.append({"run_id": "s0", "stage": "d6_extract", "exit_code": 0})
    # 두 프로세스가 동시에 승인을 시도해도 하나만 통과한다(검사와 기록이 한 잠금 안에 있다).
    results = []

    def attempt(n):
        try:
            g3_record.authorize_d6_eval(path, rules, Ledger(tmp_path / "ledger.jsonl"), f"w11-{n}")
            results.append("ok")
        except GuardError as err:
            results.append(err.code)

    threads = [threading.Thread(target=attempt, args=(n,)) for n in range(4)]
    for t in threads:
        t.start()
    for t in threads:
        t.join()
    assert sorted(results, key=str) == sorted(["ok", G3_INVALID, G3_INVALID, G3_INVALID], key=str)
    assert ledger.d6_access_count() == 1
    assert g3_record.anchor_path(ledger).exists()

    with pytest.raises(GuardError) as e:
        g3_record.authorize_d6_eval(path, rules, ledger, "w11-again")
    assert e.value.code == G3_INVALID
    assert ledger.d6_access_count() == 1

    # 원장 끝의 d6_eval 행을 지우면 사슬은 유효하지만, 원장 밖 표지와 맞지 않으므로 코드 10이다.
    lines = ledger.path.read_bytes().splitlines(keepends=True)
    ledger.path.write_bytes(b"".join(lines[:-1]))
    assert ledger.d6_access_count() == 0
    with pytest.raises(GuardError) as e:
        g3_record.authorize_d6_eval(path, rules, ledger, "w11-truncated")
    assert e.value.code == LEDGER_INTEGRITY
