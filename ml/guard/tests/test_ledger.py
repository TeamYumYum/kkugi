from __future__ import annotations

import json

import pytest

from guard.exit_codes import INPUT_REJECTED, LEDGER_INTEGRITY, RESUME_REJECTED, GuardError
from guard.ledger import RESUME_KEYS, Ledger, check_resume


def test_resume_config_mismatch(tmp_path):
    """T16: 설정 SHA가 다른 checkpoint와 사람 재개 지시 없음은 둘 다 코드 8이고 자동 재개하지 않는다."""
    ledger = Ledger(tmp_path / "ledger.jsonl")
    recorded = {k: k[0] * 64 for k in RESUME_KEYS}
    ledger.append({"run_id": "g-a1", "stage": "epoch", "epoch": 2, **recorded})

    changed = {**recorded, "config_sha": "9" * 64}
    with pytest.raises(GuardError) as e:
        check_resume(ledger, "g-a1", 2, changed, "사용자: e2에서 재개")
    assert e.value.code == RESUME_REJECTED
    with pytest.raises(GuardError) as e:
        check_resume(ledger, "g-a1", 2, recorded, None)
    assert e.value.code == RESUME_REJECTED
    assert not ledger.find(stage="resume")

    row = check_resume(ledger, "g-a1", 2, recorded, "사용자: e2에서 재개")
    assert row["stage"] == "resume" and row["resume_instruction"] == "사용자: e2에서 재개"


def test_hash_chain(tmp_path):
    """T40: 중간 행 하나를 고친 원장은 다음 기록이 코드 10으로 거부된다."""
    path = tmp_path / "ledger.jsonl"
    ledger = Ledger(path)
    for i in range(3):
        ledger.append({"run_id": f"r{i}", "stage": "block_check", "removed_count": i})
    assert len(ledger.rows()) == 3

    lines = path.read_bytes().split(b"\n")
    row = json.loads(lines[1])
    row["removed_count"] = 99
    lines[1] = json.dumps(row, sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode()
    path.write_bytes(b"\n".join(lines))
    with pytest.raises(GuardError) as e:
        ledger.append({"run_id": "r3", "stage": "block_check"})
    assert e.value.code == LEDGER_INTEGRITY
    assert len(path.read_bytes().split(b"\n")) == len(lines)


def test_new_launch_fields(tmp_path):
    """480 T12: 기동 행의 `block_rules_sha`·`block_keys_sha`는 기록되고, 모르는 필드는 여전히 코드 2다."""
    ledger = Ledger(tmp_path / "ledger.jsonl")
    row = ledger.append({"run_id": "g", "stage": "gpu_start", "block_rules_sha": "a" * 64, "block_keys_sha": "b" * 64})
    assert row["block_rules_sha"] == "a" * 64 and ledger.rows()[-1]["block_keys_sha"] == "b" * 64
    with pytest.raises(GuardError) as e:
        ledger.append({"run_id": "g", "stage": "gpu_start", "block_rules": "a" * 64})
    assert e.value.code == INPUT_REJECTED
