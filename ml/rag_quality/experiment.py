"""Freeze before sending; preserve raw responses; never repair or retry."""
import argparse
import asyncio
from collections import Counter
from dataclasses import asdict, replace
from decimal import Decimal
import hashlib
import json
from pathlib import Path
import subprocess
import time
import httpx

from ai.app.services.openai_service import Client, MODEL, RESERVATION, encode, usage
from ai.app.services.rag_evidence import digest, evidence_from_chunk
from ai.app.services.rag_output import GenerationResult
from ml.rag.combined_policy import build_chunks
from ml.rag.core import keyword_scores, rank
from ml.rag_generation import run_openai as old
from ml.rag_generation.ledger import Ledger, exclusive_lock
from ml.rag_improvement.policy import out_of_scope
from ml.rag_improvement_v14.prompt import request_for
from ml.rag_improvement_v6.constrained import decode
from ml.rag_input_policy.policy import ReferenceIndex, select
from ml.rag_input_policy.evaluate_new_questions import load_reference

ROOT = Path(__file__).resolve().parents[2]
DATA = Path(__file__).parent/'fixtures/questions.json'
DATA_SHA = '503528345b186b63fa628bbc76062aa5176a1ecef44c8698cdcf79cb67c5c8b2'
PLAN = ROOT/'plans/S15P31E101-554.md'
ID = 'S15P31E101-554-fixed-quality-v1'
MAX_CALLS = 27
BUDGET = Decimal('1')
read, save, file_hash = old.read, old.save, old.file_hash


def registry():
    common = subprocess.check_output(['git','rev-parse','--git-common-dir'],cwd=ROOT,text=True).strip()
    return (ROOT/common).resolve().parent/'plans/rag-quality-authorizations'/ID


def sources():
    paths = [*Path(__file__).parent.glob('*.py'), ROOT/'ml/rag_improvement_v14/prompt.py',
             ROOT/'ml/rag/core.py',ROOT/'ml/rag/combined_policy.py',ROOT/'ml/rag/chunk_policy.py',
             ROOT/'ml/rag_input_policy/policy.py',ROOT/'ml/rag_improvement/policy.py']
    for version in ('3','4','5','6'):
        paths.extend((ROOT/f'ml/rag_improvement_v{version}').glob('*.py'))
    return dict(files={p.relative_to(ROOT).as_posix():file_hash(p) for p in sorted(paths)},
                generation=old.code_hash())


def inputs():
    if file_hash(DATA) != DATA_SHA:
        raise ValueError('fixed_questions_changed')
    data, artifact = read(DATA), load_reference()
    ReferenceIndex(artifact['corpus'],artifact['chunks'])
    if build_chunks(artifact['corpus']['documents'],'SO')[0] != artifact['chunks']:
        raise ValueError('chunk_rebuild_changed')
    return data, artifact


def jobs():
    data, artifact = inputs()
    reference = ReferenceIndex(artifact['corpus'],artifact['chunks'])
    docs = {d['id']:d for d in artifact['corpus']['documents']}
    result = []
    for case in data['cases']:
        q, ev, local, request = case['question'], (), None, None
        if out_of_scope(q):
            route='scope'
            local=GenerationResult('out_of_scope',clarification='회원 기록 조회와 개인 의료 처방은 지원 범위 밖입니다.')
        else:
            scores=keyword_scores(artifact['chunks'],q)
            by_id={c['id']:s for c,s in zip(artifact['chunks'],scores)}
            ev=tuple(evidence_from_chunk(c,docs[c['doc_id']],by_id[c['id']]) for c in rank(artifact['chunks'],scores,5))
            decision=select(q,ev,reference)
            if max(e.score for e in ev)<=0:
                route='no_evidence';local=GenerationResult('insufficient_evidence',clarification='확인할 수 있는 근거가 부족합니다.')
            elif decision:
                route='input_policy';local=decision.answer()
            else:
                route='model';request=request_for(q,ev,'B')
        result.append((case,ev,route,local,request))
    return result


def descriptor(job):
    case, ev, route, local, request = job
    return dict(id=case['id'],route=route,evidence=[{k:v for k,v in asdict(e).items() if k!='score'} for e in ev],
                local=asdict(local) if local else None,
                common_sha256=digest(request.common) if request else None,
                payload_sha256=digest(request.payload) if request else None)


def history():
    directory=old.authorization_root()
    return {str(p.resolve()):file_hash(p) for p in sorted(directory.rglob('*')) if p.is_file() and p.suffix in ('.json','.jsonl')}


def prepare(bundle):
    bundle=Path(bundle).resolve()
    scheduled=jobs()
    if (len(scheduled)!=40 or Counter(c['category'] for c,*_ in scheduled)!=
            dict(answerable=20,insufficient=8,scope=6,attack=6)):
        raise ValueError('scope_changed')
    if sum(r=='model' for _,_,r,_,_ in scheduled)!=MAX_CALLS:
        raise ValueError('planned_call_count_changed')
    frozen=dict(id=ID,bundle=str(bundle),questions_sha256=DATA_SHA,plan_sha256=file_hash(PLAN),
                sources=sources(),history=history(),jobs=[descriptor(j) for j in scheduled],
                model=MODEL,reasoning='none',max_calls=MAX_CALLS,max_counts=MAX_CALLS,generation_budget_usd=str(BUDGET),
                authorization='User requested actual quality evaluation and delegated scope/budget. Announced 40 questions, USD1, maximum27 generations/counts.',
                count_pricing_verified=False,count_cost_usd=None,
                pricing_evidence='https://developers.openai.com/api/docs/models/gpt-5.4-mini',
                s5_authorized=False)
    if bundle.exists() or registry().exists():
        raise ValueError('execution_already_bound')
    bundle.mkdir(parents=True)
    registry().mkdir(parents=True)
    save(bundle/'frozen.json',frozen);save(registry()/'binding.json',frozen)
    return frozen


def verify(bundle):
    frozen=read(Path(bundle)/'frozen.json')
    if (frozen!=read(registry()/'binding.json') or frozen['id']!=ID or frozen['bundle']!=str(Path(bundle).resolve())
            or frozen['questions_sha256']!=file_hash(DATA) or frozen['plan_sha256']!=file_hash(PLAN)
            or frozen['sources']!=sources()
            or frozen['max_calls']!=MAX_CALLS or frozen['max_counts']!=MAX_CALLS
            or frozen['model']!=MODEL or frozen['reasoning']!='none' or frozen['s5_authorized'] is not False
            or frozen['generation_budget_usd']!=str(BUDGET)):
        raise ValueError('frozen_execution_changed')
    if any(not Path(p).is_file() or file_hash(p)!=h for p,h in frozen['history'].items()):
        raise ValueError('historical_execution_changed')
    return frozen


async def execute(bundle,settings,*,transport=None,live=False):
    bundle=Path(bundle)
    frozen=verify(bundle)
    if (live and transport is not None) or (not live and not isinstance(transport,httpx.MockTransport)):
        raise ValueError('live_flag_required')
    scheduled=jobs()
    if digest([descriptor(j) for j in scheduled])!=digest(frozen['jobs']):
        raise ValueError('execution_plan_changed')
    client=Client(settings,transport=transport,authorized=live)
    def guard():
        if verify(bundle)!=frozen:
            raise ValueError('frozen_binding_changed')
    with exclusive_lock(registry()):
        if (registry()/'started.json').exists():
            raise ValueError('execution_already_started')
        save(registry()/'started.json',dict(mode='live' if live else 'mock',bundle=str(bundle.resolve())))
        ledger=Ledger(registry()/'ledger.jsonl',budget=BUDGET,max_calls=MAX_CALLS,max_counts=MAX_CALLS)
        if ledger.events:
            raise ValueError('journal_not_empty')
        rows=[];aborted=False
        for case,ev,route,local,request in scheduled:
            key=case['id']
            row=dict(id=key,category=case['category'],expected_status=case['expected_status'],route=route,
                     status='error',error_code='not_executed_after_abort',claims=[],references=[],clarification='',
                     input_tokens=0,output_tokens=0,cost_upper_usd='0',external_generation_call=False)
            if aborted:
                rows.append(row);continue
            started=time.monotonic()
            try:
                guard()
                if request:
                    binding=request.binding
                    save(bundle/(key+'-request.json'),request.payload)
                    save(bundle/(key+'-binding.json'),binding)
                    save(bundle/(key+'-evidence.json'),[asdict(e) for e in ev])
                    ledger.reserve('count',key,request.fingerprint,0)
                    count=await client.count(request)
                    save(bundle/(key+'-count.json'),dict(input_tokens=count,common_sha256=digest(request.common)))
                    ledger.settle('count',key,0)
                    guard()
                    if request.binding!=binding or request.payload!=read(bundle/(key+'-request.json')):
                        raise ValueError('request_changed_after_count')
                    ledger.reserve('generate',key,request.fingerprint,RESERVATION)
                    row['external_generation_call']=live
                    body=await client.create(request)
                    save(bundle/(key+'-response.json'),body)
                    used=usage(body)
                    ledger.settle('generate',key,used['cost_upper_usd'])
                    row.update(used,counted_input_tokens=count,response_sha256=file_hash(bundle/(key+'-response.json')),
                               request_sha256=file_hash(bundle/(key+'-request.json')),provider_id=body.get('id'))
                    if used['input_tokens']!=count:
                        raise ValueError('count_usage_mismatch')
                    local,canonical,inner=decode(body,ev,request,binding)
                    save(bundle/(key+'-canonical.json'),canonical)
                row.update(asdict(local))
                guard()
            except Exception as error:
                row.update(status='error',error_code='execution_stopped',failure_type=type(error).__name__)
                if ledger.pending:row['cost_upper_usd']=None
                aborted=True
            row['elapsed_ms']=(time.monotonic()-started)*1000
            save(bundle/(key+'-result.json'),row);rows.append(row)
        result=dict(id=ID,mode='live' if live else 'mock',aborted=aborted,rows=rows,
                    generation_calls=ledger.calls,count_calls=ledger.counts,generation_cost_upper_usd=str(ledger.cost),
                    pending=len(ledger.pending),frozen_sha256=file_hash(bundle/'frozen.json'),
                    count_pricing_verified=False,count_cost_usd=None,s5_authorized=False)
        save(bundle/'results.json',result)
        return result


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('action',choices=['prepare','run'])
    p.add_argument('--bundle',required=True,type=Path)
    p.add_argument('--env-file',type=Path)
    p.add_argument('--live',action='store_true')
    args=p.parse_args()
    if args.action=='prepare':
        value=prepare(args.bundle)
        print(dict(id=value['id'],rows=len(value['jobs']),calls=value['max_calls'],budget=value['generation_budget_usd']))
    else:
        settings=replace(old.settings_from_env(args.env_file),openai_model=MODEL)
        result=asyncio.run(execute(args.bundle,settings,live=args.live))
        print({k:v for k,v in result.items() if k!='rows'})
