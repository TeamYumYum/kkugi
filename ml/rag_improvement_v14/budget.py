"""Successor journal preserving all five earlier journals and their locks."""
import json
import os
from contextlib import ExitStack, contextmanager
from decimal import Decimal
from pathlib import Path

from ml.rag_generation.ledger import Ledger, exclusive_lock
from ml.rag_generation.run_openai import file_hash, save
from ml.rag_improvement_v13_live import budget as previous

POOL_ID = 'S15P31E101-502-s4-cumulative-v14'
HISTORY = (*previous.HISTORY, previous.POOL_ID)
BASE_CALLS = 353
BASE_COST = Decimal('0.75888150')

def historical_hashes(root):
    root = Path(root)
    hashes = dict(previous.BASELINE_HASHES)
    if any(file_hash(root / p) != h for p, h in hashes.items()):
        raise ValueError('baseline_changed')
    for filename in ('binding.json', 'checkpoint.json', 'ledger.jsonl'):
        rel = f'{previous.POOL_ID}/{filename}'
        hashes[rel] = file_hash(root / rel)
    return hashes

class Successor(previous.Successor):
    def __init__(self, root, hashes):
        self.root = Path(root)
        self.hashes = hashes
        self.directory = self.root / POOL_ID
        self.verify_history()
        self.history = [Ledger(self.root / n / 'ledger.jsonl', budget=Decimal(3), max_calls=411, max_counts=411) for n in HISTORY]
        if any(x.pending for x in self.history):
            raise ValueError('baseline_unresolved_request')
        totals = (sum(x.calls for x in self.history), sum(x.counts for x in self.history), sum(x.cost for x in self.history))
        if totals != (BASE_CALLS, BASE_CALLS, BASE_COST):
            raise ValueError('unexpected_baseline_usage')
        self.binding = dict(hashes=hashes, baseline_calls=BASE_CALLS, baseline_usd=str(BASE_COST), max_calls=411, budget_usd='3')
        if not (self.directory / 'binding.json').exists():
            if {p.name for p in self.directory.iterdir()} != {'.execution.lock'}:
                raise ValueError('partial_pool_initialization')
            save(self.directory / 'binding.json', self.binding)
            with (self.directory / 'ledger.jsonl').open('xb') as f:
                f.flush()
                os.fsync(f.fileno())
            self.checkpoint()
        self.verify()
        self.ledger = Ledger(self.directory / 'ledger.jsonl', budget=Decimal(3)-BASE_COST, max_calls=58, max_counts=58)
        if self.pending:
            raise ValueError('unresolved_request')

    @property
    def calls(self):
        return BASE_CALLS + self.ledger.calls

    @property
    def counts(self):
        return BASE_CALLS + self.ledger.counts

    @property
    def cost(self):
        return BASE_COST + self.ledger.cost

@contextmanager
def locked_successor(root, hashes):
    root = Path(root)
    if not hashes or any(not (root / p).is_file() for p in hashes):
        raise ValueError('baseline_changed')
    (root / POOL_ID).mkdir(exist_ok=True)
    with ExitStack() as stack:
        for name in (*HISTORY, POOL_ID):
            stack.enter_context(exclusive_lock(root / name))
        pool = Successor(root, hashes)
        yield pool
        pool.verify()
        if pool.pending:
            raise ValueError('unresolved_request')
