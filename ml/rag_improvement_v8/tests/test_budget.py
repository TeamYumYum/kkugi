import json
from decimal import Decimal

import pytest

from ml.rag_generation.ledger import Ledger
from ml.rag_improvement_v8.budget import _hash, _locked_pool


@pytest.fixture
def pool(tmp_path):
    baseline = tmp_path / "v7"
    baseline.mkdir()
    (baseline / "binding.json").write_text("{}", encoding="utf-8")
    ledger = Ledger(baseline / "ledger.jsonl", budget=Decimal("3"), max_calls=284, max_counts=284)
    for index in range(120):
        for kind in ("count", "generate"):
            amount = Decimal("0.002") if kind == "generate" else Decimal(0)
            ledger.reserve(kind, f"old-{index}", "fingerprint", amount)
            ledger.settle(kind, f"old-{index}", amount)
    hashes = {name: _hash(baseline / name) for name in ("binding.json", "ledger.jsonl")}
    directory = tmp_path / "pool"
    return directory, baseline, hashes


def test_cumulative_count_cap_persists_across_versions(pool):
    for version, count in (("v8", 100), ("v9", 64)):
        with _locked_pool(*pool) as ledger:
            for i in range(count):
                for kind in ("count", "generate"):
                    ledger.reserve(kind, f"{version}-{i}", "fp", "0")
                    ledger.settle(kind, f"{version}-{i}", "0")
    with _locked_pool(*pool) as ledger:
        assert ledger.calls == ledger.counts == 284
        assert ledger.cost == Decimal("0.24")
        for kind in ("count", "generate"):
            with pytest.raises(ValueError, match="request_count_limit"):
                ledger.reserve(kind, "v10-new", "fp", "0")


def test_cumulative_cost_reservation(pool):
    with _locked_pool(*pool) as ledger:
        with pytest.raises(ValueError, match="insufficient_budget"):
            ledger.reserve("generate", "new", "fp", "2.76001")
        ledger.reserve("generate", "new", "fp", "2.76")
        assert ledger.cost + ledger.reserved == Decimal("3")
        ledger.settle("generate", "new", "2.76")
        with pytest.raises(ValueError, match="insufficient_budget"):
            ledger.reserve("generate", "new2", "fp", "0.00001")


def test_duplicate_baseline_and_current_requests(pool):
    with _locked_pool(*pool) as ledger:
        with pytest.raises(ValueError, match="duplicate_request"):
            ledger.reserve("generate", "old-0", "fp", "0")
        ledger.reserve("generate", "new", "fp", "0")
        ledger.settle("generate", "new", "0")
    with _locked_pool(*pool) as ledger:
        with pytest.raises(ValueError, match="duplicate_request"):
            ledger.reserve("generate", "new", "fp", "0")


def test_whole_stage_exclusive_lock(pool):
    with _locked_pool(*pool):
        with pytest.raises(FileExistsError):
            with _locked_pool(*pool):
                pytest.fail("second worker acquired lock")


def test_pending_request_blocks_restart(pool):
    with pytest.raises(RuntimeError, match="crash"):
        with _locked_pool(*pool) as ledger:
            ledger.reserve("generate", "unfinished", "fp", ".3")
            raise RuntimeError("crash")
    with pytest.raises(ValueError, match="unresolved_request"):
        with _locked_pool(*pool):
            pytest.fail("unresolved request reopened")


def test_baseline_change_before_and_after_network_boundary(pool):
    directory, baseline, hashes = pool
    with _locked_pool(*pool) as ledger:
        ledger.reserve("generate", "new", "fp", ".3")
        with (baseline / "ledger.jsonl").open("ab") as file:
            file.write(b"\n")
        with pytest.raises(ValueError, match="baseline_changed"):
            ledger.settle("generate", "new", "0")
        # Context exit also verifies the unchanged baseline.
        original = (baseline / "ledger.jsonl").read_bytes()[:-1]
        (baseline / "ledger.jsonl").write_bytes(original)
        ledger.settle("generate", "new", "0")
    (baseline / "binding.json").write_text('{"changed":true}', encoding="utf-8")
    with pytest.raises(ValueError, match="baseline_changed"):
        with _locked_pool(*pool):
            pytest.fail("changed baseline reopened")


@pytest.mark.parametrize("target", ["ledger.jsonl", "checkpoint.json", "binding.json"])
def test_missing_pool_files_cannot_reset_allowance(pool, target):
    with _locked_pool(*pool) as ledger:
        ledger.reserve("generate", "new", "fp", "0")
        ledger.settle("generate", "new", "0")
    (pool[0] / target).unlink()
    with pytest.raises((ValueError, FileNotFoundError)):
        with _locked_pool(*pool):
            pytest.fail("deleted state reset budget")


def test_journal_truncation_rejected(pool):
    with _locked_pool(*pool) as ledger:
        ledger.reserve("generate", "new", "fp", "0")
        ledger.settle("generate", "new", "0")
    (pool[0] / "ledger.jsonl").write_bytes(b"")
    with pytest.raises(ValueError, match="cumulative_journal_changed"):
        with _locked_pool(*pool):
            pytest.fail("journal truncation reset budget")


def test_interrupted_checkpoint_fails_closed(pool):
    with _locked_pool(*pool):
        pass
    (pool[0] / "checkpoint.next").write_text(json.dumps({}), encoding="utf-8")
    with pytest.raises(ValueError, match="interrupted_checkpoint"):
        with _locked_pool(*pool):
            pytest.fail("incomplete transaction reopened")
