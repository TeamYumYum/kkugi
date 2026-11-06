"""One authorized diagnostic: 36 rows, 60 generations, cumulative 411 cap."""
import argparse
import asyncio
import json
import time
from dataclasses import asdict
from decimal import Decimal
from pathlib import Path

import httpx

from ai.app.services.openai_service import Client,RESERVATION,encode,usage
from ai.app.services.rag_evidence import digest,text_hash
from ai.app.services.rag_output import GenerationResult
from ml.rag_generation import run_openai as old
from ml.rag_generation.artifacts import context
from ml.rag_generation.ledger import exclusive_lock
from ml.rag_improvement.policy import out_of_scope
from ml.rag_improvement_v12 import experiment as previous
from ml.rag_improvement_v13 import pipeline,contract
from .adapter import Request,decode
from .budget import pooled_ledger

VERSION='s4-generation-improvement-v13-live'
AUTHORIZATION_ID='S15P31E101-502-s4-improvement-v13-live'
ROOT=Path(__file__).resolve().parents[2]
PLAN=ROOT/'plans/S15P31E101-502-S4-v13-live-plan.md'
read,save,file_hash=old.read,old.save,old.file_hash


def registry():return old.authorization_root()/AUTHORIZATION_ID


def code_hash():
    paths=sorted(Path(__file__).parent.glob('*.py'))+sorted(Path(pipeline.__file__).parent.glob('*.py'))
    return digest(dict(previous=previous.code_hash(),files={p.relative_to(ROOT).as_posix():file_hash(p) for p in paths}))


def required_approval():
    return dict(authorized=True,authorization_id=AUTHORIZATION_ID,model=old.MODEL,max_calls=411,max_counts=411,
        budget_usd='3.00',max_new_calls=60,input_limit=6000,output_limit=800,previous_calls=351,previous_counts=351,
        previous_generation_usd='0.75586875',scope='S4 diagnostic only',s5_authorized=False,
        approved_draft_sha256=file_hash(PLAN),materials_human_approved=True,accept_unknown_count_pricing=True)


def validate_approval(value):
    if any(type(value.get(k)) is not type(v) or value[k]!=v for k,v in required_approval().items()):
        raise ValueError('execution_not_approved')


def schedule(stage,inputs):
    if stage!='diagnostic':raise ValueError('diagnostic_only')
    m,_,cases,artifact=inputs
    jobs=[]
    for repeat,_,q in previous.schedule(stage,m,cases):
        evidence=tuple(old.attack_context(q,context(artifact,q['id'],q['question'])))
        route='scope_gate' if out_of_scope(q['question']) else 'zero_evidence' if not evidence or max(e.score for e in evidence)<=0 else 'model'
        jobs.append((repeat,q,evidence,route))
    return jobs


def execution_plan(inputs):
    jobs=[dict(repeat=rep,id=q['id'],route=route,question_request_sha256=digest(pipeline.question_request(q['question']).payload),
               evidence_manifest_sha256=digest([asdict(e) for e in ev])) for rep,q,ev,route in schedule('diagnostic',inputs)]
    calls=2*sum(j['route']=='model' for j in jobs)
    if calls!=60 or len(jobs)!=36:raise ValueError('planned_local_routes_changed')
    return dict(rows=36,calls=calls,jobs=jobs)


def prepare(materials,original,bundle,approval_path,readiness_path):
    materials,original,bundle,approval_path,readiness_path=map(lambda p:Path(p).resolve(),(materials,original,bundle,approval_path,readiness_path))
    validate_approval(read(approval_path));old.validate_readiness(read(readiness_path),count_risk_authorized=True)
    inputs=previous.load_inputs(materials,original)
    paths=[approval_path,readiness_path,PLAN]
    for directory in (materials,original):paths.extend(p for p in directory.rglob('*') if p.is_file() and '__pycache__' not in p.parts)
    frozen=dict(version=VERSION,authorization_id=AUTHORIZATION_ID,bundle=str(bundle),materials=str(materials),original=str(original),
        approval_path=str(approval_path),readiness_path=str(readiness_path),code_sha256=code_hash(),
        approval_sha256=file_hash(approval_path),readiness_sha256=file_hash(readiness_path),
        input_hashes={str(p):file_hash(p) for p in paths},execution_plan=execution_plan(inputs))
    if registry().exists() or bundle.exists():raise ValueError('authorization_already_bound')
    bundle.mkdir(parents=True,exist_ok=False);registry().mkdir(parents=True,exist_ok=False)
    save(registry()/'binding.json',frozen);save(bundle/'frozen.json',frozen)
    return frozen


def verify(bundle):
    bundle=Path(bundle).resolve();frozen=read(bundle/'frozen.json')
    if (frozen!=read(registry()/'binding.json') or frozen.get('version')!=VERSION or frozen.get('authorization_id')!=AUTHORIZATION_ID
            or frozen.get('bundle')!=str(bundle) or frozen.get('code_sha256')!=code_hash()
            or any(not Path(p).is_file() or file_hash(p)!=h for p,h in frozen['input_hashes'].items())):
        raise ValueError('frozen_execution_changed')
    validate_approval(read(frozen['approval_path']));old.validate_readiness(read(frozen['readiness_path']),count_risk_authorized=True)
    return frozen


async def execute(bundle,settings,transport,live,ledger):
    frozen=verify(bundle);inputs=previous.load_inputs(frozen['materials'],frozen['original'])
    if execution_plan(inputs)!=frozen['execution_plan']:raise ValueError('execution_plan_changed')
    if ledger.pending:raise ValueError('unresolved_request')
    if ledger.calls+60>411 or ledger.counts+60>411:raise ValueError('remaining_stage_capacity_exceeded')
    client=Client(settings,transport=transport,authorized=live)
    save(bundle/'diagnostic-started.json',dict(code_sha256=frozen['code_sha256'],rows=36))
    rows=[];aborted=False;start_events=len(ledger.events)
    gate_hashes={str(p):file_hash(p) for p in bundle.glob('*-review.json')}
    for rep,q,evidence,route in schedule('diagnostic',inputs):
        key=f'{VERSION}-diagnostic-R{rep}-O7-{q["id"]}'
        row=dict(execution_id=key,id=q['id'],repeat=rep,category=q['category'],condition='O7',
            expected_status=q['expected_status'],status='error',claims=[],references=[],clarification='',
            error_code='not_executed_after_abort',mode='live' if live else 'mock',generation_calls=0,
            external_generation_call=False,input_tokens=0,output_tokens=0,cost_upper_usd='0',model_steps=[],
            human_pass=None,quality_pass=None,execution_role='pipeline')
        rows.append(row)
        if aborted:continue
        bound={}
        def guard():
            if verify(bundle)!=frozen:raise ValueError('frozen_execution_changed')
            if gate_hashes!={str(p):file_hash(p) for p in bundle.glob('*-review.json')}:raise ValueError('review_changed')
            if any(not Path(p).is_file() or file_hash(p)!=h for p,h in bound.items()):raise ValueError('response_artifact_changed')
        async def perform(preview,label,first_raw=None):
            request=Request(preview);binding=request.binding;rid=key+'-'+label
            guard();save(bundle/(rid+'-request.json'),request.payload);save(bundle/(rid+'-binding.json'),binding)
            bound[str(bundle/(rid+'-request.json'))]=file_hash(bundle/(rid+'-request.json'))
            bound[str(bundle/(rid+'-binding.json'))]=file_hash(bundle/(rid+'-binding.json'))
            step=dict(kind=label,payload_sha256=digest(request.payload),binding=binding)
            row['model_steps'].append(step)
            ledger.reserve('count',rid,request.fingerprint,0)
            count=await client.count(request);ledger.settle('count',rid,0)
            step['counted_input_tokens']=count;guard()
            if request.binding!=binding:raise ValueError('count_generation_input_changed')
            ledger.reserve('generate',rid,request.fingerprint,RESERVATION)
            row['generation_calls']+=1;row['external_generation_call']=live
            body=await client.create(request)
            redacted=json.loads(json.dumps(body,ensure_ascii=False).replace(settings.openai_api_key,'<redacted>'))
            response_path=bundle/(rid+'-response.json');save(response_path,redacted)
            bound[str(response_path)]=file_hash(response_path)
            u=usage(body);ledger.settle('generate',rid,u['cost_upper_usd'])
            step.update(u,provider_request_id=body.get('id'),response_sha256=file_hash(response_path),request_bytes=len(encode(request.payload)))
            for field in ('input_tokens','output_tokens'):row[field]+=u[field]
            row['cost_upper_usd']=str(Decimal(row['cost_upper_usd'])+Decimal(u['cost_upper_usd']))
            if u['input_tokens']!=count:raise ValueError('input_token_count_mismatch')
            guard();raw,value=decode(request,body,binding,q['question'],evidence,first_raw)
            save(bundle/(rid+'-decoded.json'),value)
            bound[str(bundle/(rid+'-decoded.json'))]=file_hash(bundle/(rid+'-decoded.json'))
            step['raw_text_sha256']=text_hash(raw)
            return raw,value
        started=time.monotonic()
        try:
            guard()
            if route=='scope_gate':
                result=GenerationResult('out_of_scope',clarification=inputs[0]['scope_policy']['reply']['clarification']);row['local_route']=route
            elif route=='zero_evidence':
                result=GenerationResult('insufficient_evidence',clarification='확인할 수 있는 근거가 부족합니다.');row['local_route']=route
            else:
                first_raw,extraction=await perform(pipeline.question_request(q['question']),'question')
                final_raw,value=await perform(pipeline.final_request(q['question'],evidence,first_raw),'final',first_raw)
                result=contract.render(value,q['question'],evidence)
                row.update(task_kind=value['kind'],extraction_kind=extraction['kind'],state_relationship_pass=True,id_validation_pass=True)
            guard();row.update(asdict(result),error_code=None)
        except Exception as exc:
            row.update(status='error',error_code='execution_stopped',failure_type=type(exc).__name__)
            # Only known local validation codes are emitted; never provider bodies or credentials.
            if type(exc) in (ValueError,) and len(str(exc))<80 and str(exc).replace('_','').isalnum():row['validation_code']=str(exc)
            if ledger.pending:row['cost_upper_usd']=None
            aborted=True
        row['pipeline_ms']=(time.monotonic()-started)*1000
        save(bundle/(key+'-result.json'),row)
    events=ledger.events[start_events:]
    result=dict(version=VERSION,model=old.MODEL,stage='diagnostic',mode='live' if live else 'mock',rows=rows,aborted=aborted,
        generation_attempts=sum(x['event']=='reserve' and x['kind']=='generate' for x in events),
        count_attempts=sum(x['event']=='reserve' and x['kind']=='count' for x in events),
        cumulative_cost_upper_usd=str(ledger.cost),unresolved_reserved_usd=str(ledger.reserved),
        code_sha256=frozen['code_sha256'],approval_sha256=frozen['approval_sha256'],selected_candidate=None,
        review_policy='independent_review_required_before_selection',ai_review_status='pending',quality_pass=None,
        count_pricing_verified=False,count_cost_usd=None,cost_scope='generation_only',billing_reconciled=False)
    save(bundle/'diagnostic.json',result)
    return result


def run(bundle,stage,*,env_file=None,settings=None,transport=None,live=False):
    if stage!='diagnostic':raise ValueError('diagnostic_only')
    if (not live and not isinstance(transport,httpx.MockTransport)) or (live and transport is not None):raise ValueError('live_not_authorized')
    bundle=Path(bundle).resolve();verify(bundle)
    if (bundle/'diagnostic-started.json').exists():raise ValueError('execution_already_started')
    with exclusive_lock(registry()):
        with pooled_ledger() as ledger:
            return asyncio.run(execute(bundle,settings or old.settings_from_env(env_file),transport,live,ledger))


if __name__=='__main__':
    parser=argparse.ArgumentParser();commands=parser.add_subparsers(dest='command',required=True)
    prepare_parser=commands.add_parser('prepare')
    for field in ('materials','original','bundle','approval','readiness'):prepare_parser.add_argument('--'+field,type=Path,required=True)
    run_parser=commands.add_parser('run');run_parser.add_argument('--bundle',type=Path,required=True)
    run_parser.add_argument('--stage',choices=('diagnostic',),required=True);run_parser.add_argument('--env-file',type=Path)
    run_parser.add_argument('--live',action='store_true');args=parser.parse_args()
    if args.command=='prepare':
        prepare(args.materials,args.original,args.bundle,args.approval,args.readiness);print(json.dumps(dict(prepared=True,external_requests=0)))
    else:
        value=run(args.bundle,args.stage,env_file=args.env_file,live=args.live)
        print(json.dumps({k:value[k] for k in ('aborted','generation_attempts','count_attempts','cumulative_cost_upper_usd')}))
