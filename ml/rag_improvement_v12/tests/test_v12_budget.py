import hashlib
import json
from decimal import Decimal

import pytest

from ml.rag_improvement_v12 import budget as b


def journal(path,calls,cost):
    events=[]
    for i in range(calls):
        for kind in ('count','generate'):
            amount=str(cost) if i==0 and kind=='generate' else '0'
            for event in ('reserve','settle'):
                events.append(dict(seq=len(events),event=event,kind=kind,id=f'{path.parent.name}-{i}',usd=amount,sha256='a'*64))
    path.write_text(''.join(json.dumps(e)+'\n' for e in events),encoding='utf-8')


@pytest.fixture
def history(tmp_path):
    for name,calls,cost in ((b.BASE_ID,120,Decimal('0.60637500')),(b.PREVIOUS_ID,150,Decimal(0)),(b.V11_ID,21,Decimal('0.03919200'))):
        p=tmp_path/name;p.mkdir();journal(p/'ledger.jsonl',calls,cost)
        (p/'binding.json').write_text('{}',encoding='utf-8')
    for name in (b.PREVIOUS_ID,b.V11_ID):
        (tmp_path/name/'checkpoint.json').write_text('{}',encoding='utf-8')
    hashes={str(p.relative_to(tmp_path)):hashlib.sha256(p.read_bytes()).hexdigest()
            for p in tmp_path.rglob('*.json*')}
    return tmp_path,hashes


def test_successor_includes_history_and_stops_at_exact_cumulative351(history):
    root,hashes=history
    with b._locked_successor(root,hashes) as pool:
        assert pool.calls==pool.counts==291 and pool.cost==Decimal('0.64556700')
        for i in range(60):
            for kind in ('count','generate'):
                pool.reserve(kind,str(i),'a'*64,0);pool.settle(kind,str(i),0)
        assert pool.calls==pool.counts==351
        for kind in ('count','generate'):
            with pytest.raises(ValueError,match='request_count_limit'):pool.reserve(kind,'extra','a'*64,0)
    assert all(hashlib.sha256((root/p).read_bytes()).hexdigest()==h for p,h in hashes.items())
    with b._locked_successor(root,hashes) as pool:assert pool.calls==351


def test_historical_cost_duplicates_and_both_old_locks_are_enforced(history):
    root,hashes=history
    with b._locked_successor(root,hashes) as pool:
        with pytest.raises(ValueError,match='insufficient_budget'):
            pool.reserve('generate','new','a'*64,Decimal(3)-pool.cost+Decimal('.00000001'))
        with pytest.raises(ValueError,match='duplicate_request'):
            pool.reserve('generate',f'{b.BASE_ID}-0','a'*64,0)
        with pytest.raises(FileExistsError):
            with b._locked_successor(root,hashes):pass


@pytest.mark.parametrize('target',['baseline','journal','binding','checkpoint','partial'])
def test_tampering_or_partial_successor_never_resets_allowance(history,target):
    root,hashes=history
    with b._locked_successor(root,hashes):pass
    directory=root/b.POOL_ID
    path={'baseline':root/b.PREVIOUS_ID/'ledger.jsonl','journal':directory/'ledger.jsonl',
          'binding':directory/'binding.json','checkpoint':directory/'checkpoint.json','partial':directory/'checkpoint.next'}[target]
    path.write_text('{}\n',encoding='utf-8')
    with pytest.raises(ValueError):
        with b._locked_successor(root,hashes):pass


def test_unsettled_request_blocks_reentry_without_clearing_history(history):
    root,hashes=history
    with pytest.raises(ValueError,match='unresolved_request'):
        with b._locked_successor(root,hashes) as pool:pool.reserve('generate','new','a'*64,Decimal('.3036'))
    with pytest.raises(ValueError,match='unresolved_request'):
        with b._locked_successor(root,hashes):pass
