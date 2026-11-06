"""Contract replays and authored examples, never new model-quality measurements."""
import json
import re
from pathlib import Path

import pytest

from ml.rag_improvement_v13 import pipeline as p,contract as c
from ml.rag_improvement_v13.tests.helpers import evidence,task,slot,first,response,raw

ROOT=Path(__file__).resolve().parents[3]
BUNDLE=ROOT/'plans/s4-improvement-v12-live'


def packet():return json.loads((BUNDLE/'diagnostic-review-input.json').read_text(encoding='utf-8'))


def evs(case):
    out=[]
    for entry in case['available_evidence']:
        e=evidence(entry['text'],entry['id'])
        from dataclasses import replace
        out.append(replace(e,doc_id=entry['doc_id'],title=entry['title'],source_url=entry['source_url'],kind=entry['kind']))
    return out


def missing_case(case):
    q=case['case']['question'];id=case['case']['id']
    # Authored offline examples only. Runtime code does not read these case IDs.
    if id=='GEN-DEV-25':
        t=task(q,subjects=['봉지'],measure='제공 횟수',unit='회',basis='봉지')
        slots=[slot(subject='봉지',measure='총 내용량',unit='g',basis='포장 전체'),
               slot('b',subject='봉지',measure='1회 제공량',unit='g',basis='1회')]
    elif id=='GEN-DEV-21':
        t=task(q,subjects=['과자'])
        slots=[slot(subject='과자',measure='나트륨',basis='1회 제공량'),
               slot('b',subject='과자',measure='용기당 제공 횟수',unit='회',basis='포장 전체')]
    elif id=='GEN-DEV-24':
        t=task(q,subjects=['식이섬유'],measure='%DV',unit='%',basis='해당 표')
        slots=[slot(subject='식이섬유',measure='적용 하루 기준량',unit='g',basis='해당 표')]
    elif id=='GEN-FINAL-13':
        t=task(q,subjects=['제품'],measure='꿀 유래 유리당',unit='g',basis='같은 제공량')
        slots=[slot(subject='제품',measure='꿀 사용량',unit='g',basis='같은 제공량'),
               slot('b',subject='제품',measure='해당 꿀의 당 함량',unit='g/g',basis='사용한 꿀')]
    else:
        assert id=='GEN-FINAL-14'
        t=task(q,subjects=['빵'],measure='지방산별 구성',unit='%',basis='공통 기준')
        slots=[slot(subject='첫 빵',measure='지방산별 실제 값과 분모',unit='%',basis='공통 기준'),
               slot('b',subject='둘째 빵',measure='지방산별 실제 값과 분모',unit='%',basis='공통 기준')]
    ids=[s['id'] for s in slots]
    v=response('missing',t,slots,paths=[dict(all_of=ids)],requested=ids)
    return t,v


@pytest.mark.parametrize('case_id',['GEN-DEV-25','GEN-DEV-21','GEN-DEV-24','GEN-FINAL-13','GEN-FINAL-14'])
def test_authored_missing_contracts_keep_complete_declared_inputs(case_id):
    case=next(c for c in packet()['cases'] if c['case']['id']==case_id)
    t,v=missing_case(case);q=case['case']['question']
    run=p.simulate(q,evs(case),first(t),raw(v))
    assert run['quality_pass'] is None and run['external_requests']==0
    assert run['rendered'].status=='insufficient_evidence'
    for s in v['response']['slots']:assert s['measure'] in run['rendered'].clarification


def test_twelve_failed_records_are_preserved_not_relabelled():
    judgments=json.loads((BUNDLE/'diagnostic-review.json').read_text(encoding='utf-8'))['judgments']
    failed={x['execution_id'] for x in judgments if x['semantic_pass'] is False or x['citation_pass'] is False}
    audit=json.loads((ROOT/'plans/S15P31E101-502-S4-v12-failure-analysis.json').read_text(encoding='utf-8'))
    assert len(failed)==12 and failed=={x['execution_id'] for x in audit['failed_rows']}
    assert audit['summary']['failure_families']=={'answered_without_requested_result':6,'incomplete_information_request':6}


def test_existing_twenty_four_passes_replay_through_supported_shapes():
    j={x['execution_id']:x for x in json.loads((BUNDLE/'diagnostic-review.json').read_text(encoding='utf-8'))['judgments']}
    replayed=0
    for case in packet()['cases']:
        q=case['case']['question']
        for row in case['outputs']:
            if not (j[row['execution_id']]['semantic_pass'] is True and j[row['execution_id']]['citation_pass'] is True):continue
            if row['status']=='insufficient_evidence':t,v=missing_case(case)
            else:
                t=task(q,subjects=[],measure='',unit='',basis='')
                v=response('scope' if row['status']=='out_of_scope' else 'explanation',t,claims=row['claims'])
            out=p.simulate(q,evs(case),first(t,'unclear'),raw(v))
            assert out['rendered'].status==row['status'] and out['quality_pass'] is None
            if row['status']=='answered':assert list(out['rendered'].claims)==row['claims']
            replayed+=1
    assert replayed==24


def test_every_existing_question_has_bounded_request_preview():
    sizes=[]
    for case in packet()['cases']:
        q=case['case']['question'];t=task(q,subjects=[],measure='',unit='',basis='')
        t['subjects']=list(dict.fromkeys([q[:20],q[-20:]]))
        quote=q[:72]
        match=re.search(r'(\d+(?:\.\d+)?)\s*(mg|g|%)',quote)
        if match:
            before,after=quote[:match.start()],quote[match.end():]
            t['given']=[dict(subject=after[i:i+20],measure=after[-20:],basis=before[-20:],
                value=match[1],unit=match[2],quote=quote) for i in (0,1)]
        # Exercise full-length metadata that is mechanically permitted. It is
        # not a claim about the semantic correctness of an actual extraction.
        for ch in ('\\','🧪'):
            t.update(measure=ch*20,unit=ch*12,basis=ch*20)
            a=first(t,'explanation')
            req=p.final_request(q,evs(case),a)
            for _ in case['outputs']:sizes.append(len(p.encode(req.payload)))
            assert len(p.encode(p.question_request(q).payload))<=12000
    assert len(sizes)==72 and max(sizes)<=12000


def test_oversized_but_well_formed_question_fails_closed_without_truncation():
    q='🧪'*1000;t=task(q,subjects=[],measure='',unit='',basis='')
    t['action']=q[:64]
    original=q
    with pytest.raises(ValueError,match='request_byte_limit'):p.final_request(q,[evidence('🧪'*180,'E'+str(i)) for i in range(5)],first(t))
    assert q==original
