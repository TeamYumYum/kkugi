"""One cumulative S4 allowance, including the immutable, already-spent v7 journal."""
import hashlib
import json
import os
from contextlib import contextmanager
from decimal import Decimal
from pathlib import Path

from ml.rag_generation.ledger import Ledger, exclusive_lock
from ml.rag_generation.run_openai import authorization_root

POOL_ID = "S15P31E101-502-s4-cumulative-v7"
BASE_ID = "S15P31E101-502-s4-improvement-v7"
BASE_HASHES = {
    "ledger.jsonl": "9f5fc8a4155b7a2aa94ef07b0662c9efe2dcc309fbf87e4857c1c45d07676137",
    "binding.json": "b619f52b7ad7b4c7f9baba821dfff9bdfa107e8adc49fdfc3f03801051ebce46",
}


def _hash(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def _write(path, value, mode="x"):
    with path.open(mode, encoding="utf-8", newline="\n") as file:
        json.dump(value, file, sort_keys=True)
        file.write("\n")
        file.flush()
        os.fsync(file.fileno())


class _Pool:
    def __init__(self, directory, baseline, hashes):
        self.directory, self.baseline, self.hashes = directory, baseline, hashes
        self._verify_baseline()
        self.base = Ledger(baseline / "ledger.jsonl", budget=Decimal("3"), max_calls=284, max_counts=284)
        if self.base.pending:
            raise ValueError("baseline_unresolved_request")
        self.binding = dict(baseline=str(baseline.resolve()), hashes=hashes,
                            budget_usd="3", max_calls=284, max_counts=284)
        binding_path = directory / "binding.json"
        journal = directory / "ledger.jsonl"
        if not binding_path.exists():
            if set(p.name for p in directory.iterdir()) != {".execution.lock"}:
                raise ValueError("partial_pool_initialization")
            _write(binding_path, self.binding)
            with journal.open("xb") as file:
                file.flush()
                os.fsync(file.fileno())
            self._checkpoint()
        self.verify()
        self.ledger = Ledger(journal, budget=Decimal("3") - self.base.cost,
                             max_calls=284 - self.base.calls, max_counts=284 - self.base.counts)
        if self.ledger.pending:
            raise ValueError("unresolved_request")

    def _verify_baseline(self):
        if any(_hash(self.baseline / name) != expected for name, expected in self.hashes.items()):
            raise ValueError("baseline_changed")

    def _checkpoint(self):
        temporary = self.directory / "checkpoint.next"
        _write(temporary, dict(sha256=_hash(self.directory / "ledger.jsonl")))
        os.replace(temporary, self.directory / "checkpoint.json")

    def verify(self):
        self._verify_baseline()
        if json.loads((self.directory / "binding.json").read_bytes()) != self.binding:
            raise ValueError("cumulative_binding_changed")
        if (self.directory / "checkpoint.next").exists():
            raise ValueError("interrupted_checkpoint")
        checkpoint = json.loads((self.directory / "checkpoint.json").read_bytes())
        if checkpoint != dict(sha256=_hash(self.directory / "ledger.jsonl")):
            raise ValueError("cumulative_journal_changed")

    @property
    def events(self):
        return self.ledger.events

    @property
    def cost(self):
        return self.base.cost + self.ledger.cost

    @property
    def calls(self):
        return self.base.calls + self.ledger.calls

    @property
    def counts(self):
        return self.base.counts + self.ledger.counts

    @property
    def reserved(self):
        return self.ledger.reserved

    @property
    def pending(self):
        return self.ledger.pending

    def reserve(self, kind, query_id, fingerprint, amount):
        self.verify()
        if (kind, query_id) in self.base.seen:
            raise ValueError("duplicate_request")
        self.ledger.reserve(kind, query_id, fingerprint, amount)
        self._checkpoint()
        self.verify()

    def settle(self, kind, query_id, amount):
        self.verify()
        self.ledger.settle(kind, query_id, amount)
        self._checkpoint()
        self.verify()


@contextmanager
def _locked_pool(directory, baseline, hashes):
    """Private injectable filesystem boundary for isolated offline tests."""
    directory.mkdir(parents=True, exist_ok=True)
    with exclusive_lock(directory):
        pool = _Pool(directory, baseline, hashes)
        yield pool
        pool.verify()
        if pool.pending:
            raise ValueError("unresolved_request")


def pooled_ledger():
    """Hold the single global lock for the entire paid stage, never a result folder."""
    root = authorization_root()
    return _locked_pool(root / POOL_ID, root / BASE_ID, BASE_HASHES)
