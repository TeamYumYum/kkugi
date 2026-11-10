"""Regression for independently observed missing-intake/zero disagreement."""
import asyncio
import copy
import json
from uuid import uuid4

from fastapi.testclient import TestClient
from app.main import app
from app.rag_chat.local import grounding, semantic, state, repair
from app.rag_chat.retrieval import get_index

QUESTION='아침에는 50mL를 내가 마셨고, 점심에는 친구가 80mL를 마셨고, 저녁에는 90mL를 내가 마셨어. 10mL에 당류 1g이야. 점심에 내가 마신 당류는 몇 g이야?'
DRAFT=dict(status='insufficient_evidence',text='점심에 본인이 마신 양이 명시되어 있지 않아 당류 섭취량을 계산할 수 없습니다. 본인이 실제 마신 양을 알려 주세요.',arithmetic=[],refs=[])
AUDIT=dict(status='answered',text="아침에는 내가 50mL, 저녁에는 내가 90mL를 마셨지만, 점심에는 친구가 80mL를 마셨다고만 명시되어 있습니다. 내가 점심에 마신 양에 대한 기록이 없으므로 점심에 내가 마신 당류는 0g입니다.",arithmetic=[dict(expression='0*(1/10)',value='0')],refs=[1])

def check(question=QUESTION,draft=None,audit=None):
    index=get_index();support=index.route(question,index.retrieve(question))[3]
    draft=copy.deepcopy(DRAFT if draft is None else draft)
    audit=copy.deepcopy(AUDIT if audit is None else audit)
    initial=state.validate(audit,semantic.snippets(question,index,support),index)
    return grounding.resolve(question,index,support,initial,dict(path='local_semantic',draft=draft,checked=audit))

def test_unsupported_zero_is_removed_after_two_real_reviews():
    result,trace=check()
    assert result['status']=='insufficient_evidence' and result['claims']==[]
    assert '0g' not in result['clarification'] and '실제로 먹거나 마신 양' in result['clarification']
    assert trace['early_safety_resolution']

def test_explicit_nonconsumption_remains_eligible_for_zero():
    assert check(QUESTION+' 나는 점심에는 전혀 마시지 않았어.') is None

def test_mathematically_proven_zero_keeps_existing_review():
    audit=copy.deepcopy(AUDIT);audit['arithmetic']=[dict(expression='80-80',value='0')]
    assert check(audit=audit) is None

def test_valid_nonzero_does_not_shortcut_review():
    audit=copy.deepcopy(AUDIT);audit['text']='실제로 마신 양의 당류는 8g입니다.';audit['arithmetic']=[dict(expression='80/10',value='8')]
    assert check(audit=audit) is None

def test_invalid_draft_does_not_shortcut_review():
    draft=copy.deepcopy(DRAFT);draft['arithmetic']=[dict(expression='1+1',value='5')]
    assert check(draft=draft) is None

def test_api_discards_unsafe_zero_without_third_generation(monkeypatch):
    monkeypatch.setenv('S5_LOCAL_MODEL_KEY','local-synthetic-test')
    calls=[]
    async def infer(system,payload):
        calls.append(payload)
        assert len(calls)<=2,'an already resolved unsupported-zero case must not generate a third answer'
        return copy.deepcopy(DRAFT if len(calls)==1 else AUDIT),{}
    monkeypatch.setattr(semantic,'infer',infer)
    monkeypatch.setattr(repair,'infer',infer)
    response=TestClient(app).post('/ai/chat',headers={'X-Request-Id':str(uuid4()),'X-Request-Timeout-Ms':'120000'},json={'question':QUESTION})
    assert response.status_code==200
    frames=[(p.splitlines()[0][7:],json.loads(p.splitlines()[1][6:])) for p in response.text.strip().split('\n\n')]
    assert len(calls)==2 and len(frames)==1 and frames[0][0]=='done'
    assert frames[0][1]['status']=='insufficient_evidence' and frames[0][1]['claimCount']==0
    assert '0g' not in frames[0][1]['clarification']
