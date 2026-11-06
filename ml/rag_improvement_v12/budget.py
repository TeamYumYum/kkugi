"""Explicit successor allowance; old journals stay immutable and locked."""
import json
import os
from contextlib import ExitStack, contextmanager
from decimal import Decimal
from pathlib import Path

from ml.rag_generation.ledger import Ledger, exclusive_lock
from ml.rag_generation.run_openai import authorization_root
from ml.rag_improvement_v8.budget import _hash, _write

POOL_ID = 'S15P31E101-502-s4-cumulative-v12'
V11_ID = 'S15P31E101-502-s4-cumulative-v11'
BASE_ID = 'S15P31E101-502-s4-improvement-v7'
PREVIOUS_ID = 'S15P31E101-502-s4-cumulative-v7'
BASELINE_HASHES = {'S15P31E101-502-s4-improvement-v7/ledger.jsonl': '9f5fc8a4155b7a2aa94ef07b0662c9efe2dcc309fbf87e4857c1c45d07676137', 'S15P31E101-502-s4-improvement-v7/binding.json': 'b619f52b7ad7b4c7f9baba821dfff9bdfa107e8adc49fdfc3f03801051ebce46', 'S15P31E101-502-s4-cumulative-v7/ledger.jsonl': '29c3f2a6496164be0b081ad30f62a225bd921abcd92c3b4a2321501a74a788dd', 'S15P31E101-502-s4-cumulative-v7/binding.json': '88c91f3abfd72757ed21979280795d5e222e399792dda6e21e3f5a2a2be398fe', 'S15P31E101-502-s4-cumulative-v7/checkpoint.json': '23bbc4b1aee02e9f60f5cdb697e1bbd37594085ccedc56d3bcd98612d7f0bdaa', 'S15P31E101-502-s4-cumulative-v11/ledger.jsonl': '83316e2ef603d153776353c828a541d357798dfa46b044b27d582234fe244f11', 'S15P31E101-502-s4-cumulative-v11/binding.json': 'd39d1aecdb298dddd2aa2ec74325942e9444c0ca65066aded77df9a31a071d1c', 'S15P31E101-502-s4-cumulative-v11/checkpoint.json': 'c2faad3db466a41355d378f0978a47240066b5d3c1852968217962ad3fe3564b'}


class Successor:
    def __init__(self, directory, root, hashes):
        self.directory, self.root, self.hashes = directory, root, hashes
        self.verify_baseline()
        self.base = Ledger(root/BASE_ID/'ledger.jsonl', budget=Decimal(3), max_calls=284, max_counts=284)
        self.previous = Ledger(root/PREVIOUS_ID/'ledger.jsonl', budget=Decimal(3)-self.base.cost,
                               max_calls=284-self.base.calls, max_counts=284-self.base.counts)
        self.v11=Ledger(root/V11_ID/'ledger.jsonl',budget=Decimal(3)-self.base.cost-self.previous.cost,
                        max_calls=330-self.base.calls-self.previous.calls,max_counts=330-self.base.counts-self.previous.counts)
        if self.base.pending or self.previous.pending or self.v11.pending:
            raise ValueError('baseline_unresolved_request')
        self.base_calls=self.base.calls+self.previous.calls+self.v11.calls
        self.base_counts=self.base.counts+self.previous.counts+self.v11.counts
        self.base_cost=self.base.cost+self.previous.cost+self.v11.cost
        if (self.base_calls,self.base_counts,self.base_cost)!=(291,291,Decimal('0.64556700')):
            raise ValueError('unexpected_baseline_usage')
        self.binding=dict(baseline_root=str(root.resolve()),hashes=hashes,max_calls=351,max_counts=351,
                          budget_usd='3',baseline_calls=291,baseline_counts=291,baseline_usd=str(self.base_cost))
        if not (directory/'binding.json').exists():
            if {p.name for p in directory.iterdir()}!={'.execution.lock'}:
                raise ValueError('partial_pool_initialization')
            _write(directory/'binding.json',self.binding)
            with (directory/'ledger.jsonl').open('xb') as file:
                file.flush();os.fsync(file.fileno())
            self.checkpoint()
        self.verify()
        self.ledger=Ledger(directory/'ledger.jsonl',budget=Decimal(3)-self.base_cost,
                           max_calls=351-self.base_calls,max_counts=351-self.base_counts)
        if self.ledger.pending:raise ValueError('unresolved_request')

    def verify_baseline(self):
        if not self.hashes or any(_hash(self.root/p)!=h for p,h in self.hashes.items()):
            raise ValueError('baseline_changed')

    def checkpoint(self):
        _write(self.directory/'checkpoint.next',dict(sha256=_hash(self.directory/'ledger.jsonl')))
        os.replace(self.directory/'checkpoint.next',self.directory/'checkpoint.json')

    def verify(self):
        self.verify_baseline()
        if json.loads((self.directory/'binding.json').read_bytes())!=self.binding:
            raise ValueError('cumulative_binding_changed')
        if (self.directory/'checkpoint.next').exists():raise ValueError('interrupted_checkpoint')
        if json.loads((self.directory/'checkpoint.json').read_bytes())!=dict(sha256=_hash(self.directory/'ledger.jsonl')):
            raise ValueError('cumulative_journal_changed')

    @property
    def events(self):return self.ledger.events

    @property
    def calls(self):return self.base_calls+self.ledger.calls

    @property
    def counts(self):return self.base_counts+self.ledger.counts

    @property
    def cost(self):return self.base_cost+self.ledger.cost

    @property
    def reserved(self):return self.ledger.reserved

    @property
    def pending(self):return self.ledger.pending

    def reserve(self,kind,query_id,fingerprint,amount):
        self.verify()
        if (kind,query_id) in self.base.seen or (kind,query_id) in self.previous.seen or (kind,query_id) in self.v11.seen:
            raise ValueError('duplicate_request')
        self.ledger.reserve(kind,query_id,fingerprint,amount);self.checkpoint();self.verify()

    def settle(self,kind,query_id,amount):
        self.verify();self.ledger.settle(kind,query_id,amount);self.checkpoint();self.verify()


@contextmanager
def _locked_successor(root, hashes):
    """Use the old execution locks too, so old runners cannot spend concurrently."""
    root=Path(root);directory=root/POOL_ID
    # Verify existence before mkdir; missing history must never create a new pool.
    if not hashes or any(not (root/p).is_file() for p in hashes):raise ValueError('baseline_changed')
    directory.mkdir(exist_ok=True)
    with ExitStack() as stack:
        for path in (root/BASE_ID,root/PREVIOUS_ID,root/V11_ID,directory):
            stack.enter_context(exclusive_lock(path))
        pool=Successor(directory,root,hashes)
        yield pool
        pool.verify()
        if pool.pending:raise ValueError('unresolved_request')


def pooled_ledger():
    return _locked_successor(authorization_root(),BASELINE_HASHES)
