"""New sixty-call allowance; all historical journals stay read-only."""
import json
import os
from contextlib import ExitStack,contextmanager
from decimal import Decimal
from pathlib import Path

from ml.rag_generation.ledger import Ledger,exclusive_lock
from ml.rag_generation.run_openai import authorization_root,file_hash,save
from ml.rag_improvement_v12.budget import BASELINE_HASHES as PREVIOUS_HASHES

POOL_ID='S15P31E101-502-s4-cumulative-v13-live'
HISTORY=('S15P31E101-502-s4-improvement-v7','S15P31E101-502-s4-cumulative-v7',
         'S15P31E101-502-s4-cumulative-v11','S15P31E101-502-s4-cumulative-v12')
BASELINE_HASHES={**PREVIOUS_HASHES,
 'S15P31E101-502-s4-cumulative-v12/binding.json':'4a5557c5eb1773d37bbcbb759b00435b37ca23bb0eeb1891e632a07d9226632c',
 'S15P31E101-502-s4-cumulative-v12/checkpoint.json':'0d8b3ebad7d049b2fa35fee6c19362e8e49d280a5db962845ae2580b3644b9ca',
 'S15P31E101-502-s4-cumulative-v12/ledger.jsonl':'eeefff7ef55c865e1949c7bcb42c1aea738f34f5512fe9288b53f4d04577b900'}


class Successor:
    def __init__(self,root,hashes):
        self.root=Path(root);self.hashes=hashes;self.directory=self.root/POOL_ID
        self.verify_history()
        self.history=[Ledger(self.root/name/'ledger.jsonl',budget=Decimal(3),max_calls=411,max_counts=411) for name in HISTORY]
        if any(x.pending for x in self.history):raise ValueError('baseline_unresolved_request')
        if (sum(x.calls for x in self.history),sum(x.counts for x in self.history),sum(x.cost for x in self.history))!=(351,351,Decimal('0.75586875')):
            raise ValueError('unexpected_baseline_usage')
        self.binding=dict(baseline_root=str(self.root.resolve()),hashes=hashes,baseline_calls=351,
            baseline_counts=351,baseline_usd='0.75586875',max_calls=411,max_counts=411,budget_usd='3')
        if not (self.directory/'binding.json').exists():
            if {p.name for p in self.directory.iterdir()}!={'.execution.lock'}:raise ValueError('partial_pool_initialization')
            save(self.directory/'binding.json',self.binding)
            with (self.directory/'ledger.jsonl').open('xb') as f:f.flush();os.fsync(f.fileno())
            self.checkpoint()
        self.verify()
        self.ledger=Ledger(self.directory/'ledger.jsonl',budget=Decimal(3)-Decimal('0.75586875'),max_calls=60,max_counts=60)
        if self.pending:raise ValueError('unresolved_request')

    def verify_history(self):
        if not self.hashes or any(not (self.root/p).is_file() or file_hash(self.root/p)!=h for p,h in self.hashes.items()):
            raise ValueError('baseline_changed')

    def verify(self):
        self.verify_history()
        if json.loads((self.directory/'binding.json').read_bytes())!=self.binding:raise ValueError('cumulative_binding_changed')
        if (self.directory/'checkpoint.next').exists():raise ValueError('interrupted_checkpoint')
        if json.loads((self.directory/'checkpoint.json').read_bytes())!=dict(sha256=file_hash(self.directory/'ledger.jsonl')):
            raise ValueError('cumulative_journal_changed')

    def checkpoint(self):
        save(self.directory/'checkpoint.next',dict(sha256=file_hash(self.directory/'ledger.jsonl')))
        os.replace(self.directory/'checkpoint.next',self.directory/'checkpoint.json')

    @property
    def events(self):return self.ledger.events
    @property
    def calls(self):return 351+self.ledger.calls
    @property
    def counts(self):return 351+self.ledger.counts
    @property
    def cost(self):return Decimal('0.75586875')+self.ledger.cost
    @property
    def reserved(self):return self.ledger.reserved
    @property
    def pending(self):return self.ledger.pending

    def reserve(self,kind,key,fingerprint,amount):
        self.verify()
        if any((kind,key) in x.seen for x in self.history):raise ValueError('duplicate_request')
        self.ledger.reserve(kind,key,fingerprint,amount);self.checkpoint();self.verify()

    def settle(self,kind,key,amount):
        self.verify();self.ledger.settle(kind,key,amount);self.checkpoint();self.verify()


@contextmanager
def locked_successor(root,hashes):
    root=Path(root)
    if not hashes or any(not (root/p).is_file() for p in hashes):raise ValueError('baseline_changed')
    directory=root/POOL_ID;directory.mkdir(exist_ok=True)
    with ExitStack() as stack:
        for folder in (*HISTORY,POOL_ID):stack.enter_context(exclusive_lock(root/folder))
        pool=Successor(root,hashes)
        yield pool
        pool.verify()
        if pool.pending:raise ValueError('unresolved_request')


def pooled_ledger():return locked_successor(authorization_root(),BASELINE_HASHES)
