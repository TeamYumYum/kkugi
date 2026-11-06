"""Durable append-only experiment journal, exclusive lock, conservative cost reservation."""
import json
import os
from contextlib import contextmanager
from decimal import Decimal
from pathlib import Path


@contextmanager
def exclusive_lock(directory):
    path = Path(directory) / ".execution.lock"
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    try:
        os.write(fd, str(os.getpid()).encode())
        os.fsync(fd)
        yield
    finally:
        os.close(fd)
        path.unlink()


class Ledger:
    def __init__(self, path, *, budget=Decimal("2"), max_calls=60, max_counts=59):
        self.path = Path(path)
        self.budget, self.max_calls, self.max_counts = budget, max_calls, max_counts
        self.events = []
        if self.path.exists():
            raw = self.path.read_bytes()
            if raw and not raw.endswith(b"\n"):
                raise ValueError("incomplete_journal")
            self.events = [json.loads(line) for line in raw.splitlines()]
        self._replay()

    def _replay(self):
        self.cost, self.reserved = Decimal(0), Decimal(0)
        self.counts, self.calls = 0, 0
        self.seen, self.pending = set(), {}
        for seq, event in enumerate(self.events):
            if event["seq"] != seq:
                raise ValueError("journal_sequence")
            key = (event["kind"], event["id"])
            if event["event"] == "reserve":
                if key in self.seen:
                    raise ValueError("duplicate_request")
                amount = Decimal(event["usd"])
                if not amount.is_finite() or amount < 0:
                    raise ValueError("invalid_reservation")
                self.seen.add(key)
                self.pending[key] = amount
                self.reserved += amount
                if key[0] == "count": self.counts += 1
                elif key[0] == "generate": self.calls += 1
                else: raise ValueError("invalid_request_kind")
            elif event["event"] == "settle":
                reservation = self.pending.pop(key)
                amount = Decimal(event["usd"])
                if not amount.is_finite() or not 0 <= amount <= reservation:
                    raise ValueError("invalid_settlement")
                self.reserved -= reservation
                self.cost += amount
            else:
                raise ValueError("invalid_journal_event")
            if self.cost + self.reserved > self.budget or self.calls > self.max_calls or self.counts > self.max_counts:
                raise ValueError("journal_budget_exceeded")

    def _append(self, event):
        line = {"seq": len(self.events), **event}
        # Caller holds exclusive_lock for the whole stage, not just each append.
        with self.path.open("ab") as f:
            f.write((json.dumps(line, sort_keys=True) + "\n").encode())
            f.flush()
            os.fsync(f.fileno())
        self.events.append(line)
        self._replay()

    def reserve(self, kind, query_id, fingerprint, amount):
        amount = Decimal(amount)
        if self.pending:
            raise ValueError("unresolved_request")
        if (kind, query_id) in self.seen:
            raise ValueError("duplicate_request")
        if not amount.is_finite() or amount < 0 or self.cost + self.reserved + amount > self.budget:
            raise ValueError("insufficient_budget")
        if kind not in ("count", "generate"):
            raise ValueError("invalid_request_kind")
        if (kind == "count" and self.counts >= self.max_counts) or (kind == "generate" and self.calls >= self.max_calls):
            raise ValueError("request_count_limit")
        self._append(dict(event="reserve", kind=kind, id=query_id, sha256=fingerprint, usd=str(amount)))

    def settle(self, kind, query_id, amount):
        amount = Decimal(amount)
        reserve = self.pending[(kind, query_id)]
        if not amount.is_finite() or not 0 <= amount <= reserve:
            raise ValueError("invalid_settlement")
        self._append(dict(event="settle", kind=kind, id=query_id, usd=str(amount)))
