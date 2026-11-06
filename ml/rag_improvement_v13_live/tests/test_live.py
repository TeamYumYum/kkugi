import copy
import json
import shutil
from contextlib import contextmanager
from decimal import Decimal
from pathlib import Path

import httpx
import pytest

from ai.app.services.openai_service import OpenAIError
from ml.rag_generation.ledger import Ledger,exclusive_lock
from ml.rag_generation.run_openai import authorization_root
from ml.tests.rag_support import response,settings
from ml.rag_improvement_v13 import pipeline
from ml.rag_improvement_v13.tests.helpers import Q,evidence,first,raw,response as typed_response
from ml.rag_improvement_v13_live import adapter,budget,experiment as r


@pytest.fixture
def package(tmp_path,monkeypatch):
    monkeypatch.setattr(r,'registry',lambda:tmp_path/'registry')
    @contextmanager
    def pool():yield Ledger(tmp_path/'journal',budget=Decimal('3'),max_calls=60,max_counts=60)
    monkeypatch.setattr(r,'pooled_ledger',pool)
    ap=tmp_path/'approval.json';ready=tmp_path/'ready.json';bundle=tmp_path/'bundle'
    r.save(ap,r.required_approval());r.save(ready,r.read(r.ROOT/'plans/s4-improvement-v12-readiness.json'))
    r.prepare(r.ROOT/'plans/s4-improvement-v2-review',r.ROOT/'plans/s4-generation-reviewed-v1',bundle,ap,ready)
    return bundle


def mock_reply(body):
    data=json.loads(body['input']);q=data['question']
    task=dict(action=q[:64],subjects=[],measure='',unit='',basis='',given=[])
    if body['text']['format']['name'].endswith('question'):
        value=dict(kind='explanation',task=task)
    else:
        value=dict(response=dict(kind='explanation',task=task,
            result=dict(status='answered',claims=[dict(text='합성 검사용 설명입니다.',citation_ids=[data['evidence'][0]['id']])])) )
    return response(value)


def transport(seen,alter=None):
    def handle(req):
        body=json.loads(req.content);seen.append((req.url.path,body))
        if alter is not None:
            special=alter(req,body,len(seen))
            if special is not None:return special
        if req.url.path.endswith('input_tokens'):
            return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        return httpx.Response(200,json=mock_reply(body))
    return httpx.MockTransport(handle)


def test_adapter_preserves_schema_input_and_decodes_original_response():
    for preview in (pipeline.question_request(Q),pipeline.final_request(Q,[evidence()],first())):
        request=adapter.Request(preview)
        assert request.payload==preview.payload
        assert all(request.payload[k]==v for k,v in request.common.items())
        assert request.common['text']==preview.payload['text']
    request=adapter.Request(pipeline.final_request(Q,[evidence()],first()))
    text,value=adapter.decode(request,response(typed_response()),request.binding,Q,[evidence()],first())
    assert json.loads(text)==typed_response() and value['kind']=='quantity'
    changed=copy.deepcopy(request.binding);changed['schema_sha256']='0'*64
    with pytest.raises(ValueError,match='request_binding_changed'):
        adapter.decode(request,response(typed_response()),changed,Q,[evidence()],first())


@pytest.mark.parametrize('case',['incomplete','refusal','annotations','role','duplicate'])
def test_adapter_rejects_incomplete_or_non_text_output(case):
    body=response(typed_response())
    if case=='incomplete':body['status']='incomplete'
    if case=='refusal':body['output'][0]['content'][0]['type']='refusal'
    if case=='annotations':body['output'][0]['content'][0]['annotations']=[{}]
    if case=='role':body['output'][0]['role']='user'
    if case=='duplicate':body['output'][0]['content'][0]['text']='{"a":1,"a":2}'
    with pytest.raises(ValueError):adapter.response_text(body)


def test_whole_schedule_and_full_mock_usage(package):
    seen=[];result=r.run(package,'diagnostic',settings=settings(),transport=transport(seen))
    assert not result['aborted'] and len(result['rows'])==36
    assert result['generation_attempts']==result['count_attempts']==60 and len(seen)==120
    assert sum(row['generation_calls']==2 for row in result['rows'])==30
    assert sum(row.get('local_route')=='scope_gate' for row in result['rows'])==6
    for i in range(0,len(seen),2):assert {k:seen[i+1][1][k] for k in seen[i][1]}==seen[i][1]
    assert sum(x['input_tokens'] for x in result['rows'])==6000
    assert sum(x['output_tokens'] for x in result['rows'])==1200
    assert Decimal(result['cumulative_cost_upper_usd'])==Decimal('0.00990')
    assert result['quality_pass'] is None and result['selected_candidate'] is None
    for row in result['rows']:
        for step in row['model_steps']:
            assert len(step['raw_text_sha256'])==64 and step['counted_input_tokens']==step['input_tokens']==100
            assert step['request_bytes']<=12000
    with pytest.raises(ValueError,match='execution_already_started'):
        r.run(package,'diagnostic',settings=settings(),transport=transport(seen))
    assert len(seen)==120


@pytest.mark.parametrize('case',['invalid_question','invalid_final','lost_question','lost_final','count_mismatch','input_limit','incomplete'])
def test_failure_paths_stop_every_later_call(package,case):
    seen=[]
    def alter(req,body,n):
        if n==1 and case=='input_limit':return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=6001))
        if n in (2,4):
            stage='question' if n==2 else 'final'
            if case=='lost_'+stage:raise httpx.ReadTimeout('synthetic response loss')
            if case=='invalid_'+stage:return httpx.Response(200,json=response(dict(unexpected=True)))
            if case=='count_mismatch' and n==2:
                result=mock_reply(body);result['usage']['input_tokens']=101;result['usage']['total_tokens']=121
                return httpx.Response(200,json=result)
            if case=='incomplete' and n==2:
                result=mock_reply(body);result['status']='incomplete';return httpx.Response(200,json=result)
    result=r.run(package,'diagnostic',settings=settings(),transport=transport(seen,alter))
    assert result['aborted'] and result['rows'][0]['error_code']=='execution_stopped'
    assert all(row['error_code']=='not_executed_after_abort' for row in result['rows'][1:])
    assert len(seen)==(1 if case=='input_limit' else 4 if case.endswith('final') else 2)
    journal=Ledger(package.parent/'journal',budget=Decimal('3'),max_calls=60,max_counts=60)
    if case.startswith('lost_'):
        assert journal.pending and journal.reserved==Decimal('0.3036')
        assert result['rows'][0]['cost_upper_usd'] is None


@pytest.mark.parametrize('case',['approval','question_response','request_file','review','both_frozen'])
def test_count_generation_guard_blocks_changed_files(package,case):
    seen=[]
    def alter(req,body,n):
        if n==(3 if case=='question_response' else 1):
            if case=='both_frozen':
                value=r.read(package/'frozen.json');value['execution_plan']['jobs'][0]['route']='scope_gate'
                for path in (package/'frozen.json',r.registry()/'binding.json'):path.write_text(json.dumps(value),encoding='utf-8')
                return
            if case=='approval':path=Path(r.read(package/'frozen.json')['approval_path'])
            elif case=='question_response':path=next(package.glob('*-question-response.json'))
            elif case=='request_file':path=next(package.glob('*-question-request.json'))
            else:path=package/'unexpected-review.json'
            path.write_text('{}',encoding='utf-8')
    result=r.run(package,'diagnostic',settings=settings(),transport=transport(seen,alter))
    assert result['aborted'] and len(seen)==(3 if case=='question_response' else 1)


@pytest.mark.parametrize('stage',['S5','regression','confirmation'])
def test_s5_and_extra_stages_are_rejected(package,stage):
    with pytest.raises(ValueError,match='diagnostic_only'):r.run(package,stage,settings=settings(),transport=transport([]))
    assert not (package/'diagnostic-started.json').exists()


def test_live_transport_requires_explicit_mode(package):
    with pytest.raises(ValueError,match='live_not_authorized'):r.run(package,'diagnostic',settings=settings())
    with pytest.raises(ValueError,match='live_not_authorized'):r.run(package,'diagnostic',settings=settings(),transport=transport([]),live=True)


@pytest.fixture
def historical(tmp_path):
    from ml.tests.rag_support import verify_archive
    actual=verify_archive()/'history';root=tmp_path/'authorization';root.mkdir()
    for name in budget.HISTORY:shutil.copytree(actual/name,root/name)
    return root


def test_pool_caps_and_preserves_all_history(historical):
    original={p:r.file_hash(p) for p in historical.rglob('*') if p.is_file()}
    with budget.locked_successor(historical,budget.BASELINE_HASHES) as pool:
        assert pool.calls==pool.counts==351 and pool.cost==Decimal('0.75586875')
        for i in range(60):
            pool.reserve('count',str(i),'a'*64,0);pool.settle('count',str(i),0)
            pool.reserve('generate',str(i),'a'*64,'0.3036');pool.settle('generate',str(i),'0.001')
        assert pool.calls==pool.counts==411
        for kind in ('count','generate'):
            with pytest.raises(ValueError,match='request_count_limit'):pool.reserve(kind,'overflow','a'*64,0)
        assert all((historical/name/'.execution.lock').exists() for name in budget.HISTORY)
    assert all(r.file_hash(p)==h for p,h in original.items())
    assert not list(historical.rglob('.execution.lock'))


@pytest.mark.parametrize('case',['history','checkpoint','binding','pending','budget','duplicate','locked'])
def test_pool_rejects_changed_or_unsafe_history(historical,case):
    if case=='locked':
        with exclusive_lock(historical/budget.HISTORY[0]):
            with pytest.raises(FileExistsError):
                with budget.locked_successor(historical,budget.BASELINE_HASHES):pass
        return
    with budget.locked_successor(historical,budget.BASELINE_HASHES) as pool:
        if case=='history':path=historical/budget.HISTORY[-1]/'ledger.jsonl'
        elif case=='checkpoint':path=pool.directory/'checkpoint.json'
        elif case=='binding':path=pool.directory/'binding.json'
        else:path=None
        if path:
            prior=path.read_bytes();path.write_bytes(b'{}')
            with pytest.raises(ValueError):pool.reserve('count','x','a'*64,0)
            path.write_bytes(prior)
        elif case=='budget':
            with pytest.raises(ValueError,match='insufficient_budget'):pool.reserve('generate','x','a'*64,3)
        elif case=='duplicate':
            key=next(key for x in pool.history for key in x.seen)
            with pytest.raises(ValueError,match='duplicate_request'):pool.reserve(key[0],key[1],'a'*64,0)
        elif case=='pending':
            pool.reserve('generate','x','a'*64,'0.3036')
            with pytest.raises(ValueError,match='unresolved_request'):pool.reserve('count','y','a'*64,0)
            pool.settle('generate','x',0)


def test_pending_journal_cannot_resume(historical):
    with pytest.raises(ValueError,match='unresolved_request'):
        with budget.locked_successor(historical,budget.BASELINE_HASHES) as pool:pool.reserve('generate','x','a'*64,'0.3036')
    with pytest.raises(ValueError,match='unresolved_request'):
        with budget.locked_successor(historical,budget.BASELINE_HASHES):pass
