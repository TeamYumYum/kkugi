"""S4 v11: requirement decomposition with independent final status and cumulative330 cap."""
import argparse
import asyncio
import hashlib
import json
import re
import time
from dataclasses import asdict
from decimal import Decimal
from pathlib import Path

import httpx

from ai.app.services.openai_service import Client, RESERVATION, encode, usage
from ai.app.services.rag_evidence import digest
from ai.app.services.rag_output import GenerationResult
from ai.app.services.rag_prompt import SYSTEM
from ml.rag_generation import run_openai as old
from ml.rag_generation.artifacts import context, validate_ranking
from ml.rag_generation.ledger import Ledger, exclusive_lock
from ml.rag_improvement.policy import out_of_scope
from ml.rag_improvement import experiment as v2
from ml.rag_improvement_v3 import experiment as v3
from ml.rag_improvement_v4 import experiment as v4
from ml.rag_improvement_v5 import experiment as v5
from ml.rag_improvement_v6 import experiment as v6
from ml.rag_improvement_v7 import experiment as v7
from ml.rag_improvement_v8 import experiment as v8
from ml.rag_improvement_v9 import experiment as v9
from .budget import pooled_ledger
from ml.rag_improvement_v10 import experiment as v10
from .constrained import planner_for, final_for, decode_plan, decode_final, maximum_plans

VERSION = "s4-generation-improvement-v11"
AUTHORIZATION_ID = "S15P31E101-502-s4-improvement-v11"
REVIEW_MANIFEST = "2ca41c8d4488758fd00449c18cda220a68ed5e553aaad9eca7e03bffe8dcb5aa"
APPROVED_DRAFT = "7618251d2644190f290efec49a06425dbd9bfb6d601e2b99975b728e219f4960"
CONDITIONS = ("O5",)
REVIEWER_SESSION = "/root/v11_eval"
IMPLEMENTATION_SESSION = "/root"
DIAGNOSTIC_IDS = ("GEN-DEV-25", "GEN-DEV-33", "GEN-DEV-39", "GEN-FINAL-13", "GEN-FINAL-14",
    "GEN-DEV-09", "GEN-DEV-17", "GEN-DEV-21", "GEN-DEV-24", "GEN-DEV-30", "GEN-DEV-36", "GEN-DEV-38")
read, save, file_hash = old.read, old.save, old.file_hash


def registry():
    return old.authorization_root() / AUTHORIZATION_ID


def code_hash():
    return digest(dict(v10=v10.code_hash(), v11={p.name:p.read_text(encoding="utf-8")
        for p in Path(__file__).parent.glob("*.py")}))


def load_inputs(materials, original):
    if v10.code_hash() != 'bc807b6f128a2c4e8b19b7422598a2a4b5a333490517a8a68366090518a6e89a':
        raise ValueError('v10_code_changed')
    draft=Path(__file__).resolve().parents[2]/'plans/S15P31E101-502-S4-v11-plan.md'
    if file_hash(draft)!=APPROVED_DRAFT:raise ValueError('approved_draft_changed')
    blocks=re.findall(r'```text\n(.*?)\n```',draft.read_text(encoding='utf-8'),re.S)
    if len(blocks)!=2:raise ValueError('approved_prompt_blocks_changed')
    m,p,cases,artifact=v10.load_inputs(materials,original)
    prompts={'O5':dict(instructions=SYSTEM,planner_instructions=blocks[0],final_suffix=blocks[1],
        sha256=digest(blocks),representation='E1',id_method='O',prompt_variant='P5')}
    return m,prompts,cases,artifact


def prepare(materials, original, bundle, approval_path, readiness_path):
    materials, original, bundle, approval_path, readiness_path = map(
        lambda p: Path(p).resolve(), (materials, original, bundle, approval_path, readiness_path))
    inputs = load_inputs(materials, original)
    plan = execution_plan(inputs)
    approval = read(approval_path)
    required = dict(authorized=True, authorization_id=AUTHORIZATION_ID,
        review_manifest_sha256=REVIEW_MANIFEST, approved_draft_sha256=APPROVED_DRAFT,
        model=old.MODEL, budget_usd="3.00",
        max_calls=330, max_counts=330, input_limit=6000, output_limit=800,
        id_methods=["O"], state_schema_authorized=True,
        execution_mode="diagnostic_two_stage", max_new_calls=60,
        independent_ai_review_authorized=True,reviewer_session_id=REVIEWER_SESSION,
        implementation_session_id=IMPLEMENTATION_SESSION,
        accept_unknown_count_pricing=True, materials_human_approved=True)
    if any(type(approval.get(k)) is not type(v) or approval.get(k) != v for k, v in required.items()):
        raise ValueError("execution_not_approved")
    old.validate_readiness(read(readiness_path), count_risk_authorized=True)
    if registry().exists():
        raise ValueError("authorization_already_bound")
    frozen = dict(version=VERSION, authorization_id=AUTHORIZATION_ID,
        materials=str(materials), original=str(original), bundle=str(bundle),
        approval_path=str(approval_path), approval_sha256=file_hash(approval_path),
        readiness_path=str(readiness_path), readiness_sha256=file_hash(readiness_path),
        code_sha256=code_hash(), review_manifest_sha256=REVIEW_MANIFEST,
        approved_draft_sha256=APPROVED_DRAFT, execution_plan=plan)
    bundle.mkdir(parents=True, exist_ok=False)
    registry().mkdir(parents=True, exist_ok=True)
    save(registry() / "binding.json", frozen)
    save(bundle / "frozen.json", frozen)
    return frozen


def verify(bundle):
    frozen = read(Path(bundle) / "frozen.json")
    if (frozen != read(registry() / "binding.json") or frozen["version"] != VERSION or
            frozen["authorization_id"] != AUTHORIZATION_ID or frozen["bundle"] != str(Path(bundle).resolve()) or
            frozen.get("approved_draft_sha256") != APPROVED_DRAFT or
            frozen["review_manifest_sha256"] != REVIEW_MANIFEST or frozen["code_sha256"] != code_hash() or
            frozen["approval_sha256"] != file_hash(frozen["approval_path"]) or
            frozen["readiness_sha256"] != file_hash(frozen["readiness_path"])):
        raise ValueError("frozen_execution_changed")
    approval=read(frozen['approval_path'])
    if (approval.get('max_calls')!=330 or approval.get('max_counts')!=330 or
            approval.get('max_new_calls')!=60 or approval.get('budget_usd')!='3.00'):
        raise ValueError('execution_not_approved')
    old.validate_readiness(read(frozen["readiness_path"]), count_risk_authorized=True)
    inputs = load_inputs(frozen["materials"], frozen["original"])
    if frozen.get('execution_plan') != execution_plan(inputs):
        raise ValueError('execution_plan_changed')
    return frozen, inputs


def schedule(stage, materials, cases, selected=None):
    if stage != 'diagnostic':raise ValueError('diagnostic_only')
    by_id={q['id']:q for q in cases}
    return [(rep,'O5',by_id[i]) for rep in (1,2,3) for i in DIAGNOSTIC_IDS]


def execution_plan(inputs):
    m, prompts, cases, artifact = inputs
    jobs=[];profile=prompts['O5']
    for repeat,condition,q in schedule('diagnostic',m,cases):
        evidence=old.attack_context(q,context(artifact,q['id'],q['question']))
        request=planner_for(q['question'],evidence,profile['planner_instructions'])
        route=('scope_gate' if out_of_scope(q['question']) else
               'zero_evidence' if not evidence or max(e.score for e in evidence)<=0 else 'model')
        finals=[final_for(q['question'],evidence,profile['instructions'],profile['final_suffix'],p,request.binding)
                for p in maximum_plans(request.wire_ids)]
        jobs.append(dict(repeat=repeat,condition=condition,id=q['id'],route=route,
            planner_payload_sha256=request.fingerprint,planner_bytes=len(encode(request.payload)),
            final_max_bytes=max(len(encode(x.payload)) for x in finals),
            final_schemas_sha256=digest([x.common['text']['format'] for x in finals])))
    calls=2*sum(x['route']=='model' for x in jobs)
    if calls!=60:raise ValueError('planned_local_routes_changed')
    return dict(diagnostic=dict(calls=calls,rows=len(jobs),jobs=jobs))


def remaining_capacity(frozen, stage, ledger):
    if stage!='diagnostic':raise ValueError('diagnostic_only')
    needed=frozen['execution_plan']['diagnostic']['calls']
    if ledger.calls+needed>330 or ledger.counts+needed>330:
        raise ValueError('remaining_stage_capacity_exceeded')


def reviewed(bundle,stage):
    path=Path(bundle)/(stage+'.json');result=read(path)
    review=read(Path(bundle)/(stage+'-review.json'))
    if stage != 'diagnostic':raise ValueError('diagnostic_only')
    expected_size=36
    ids={row['execution_id'] for row in result['rows']}
    judgments=review.get('judgments',[])
    frozen=read(Path(bundle)/'frozen.json')
    if (result['aborted'] or result['mode']!='live' or len(result['rows'])!=expected_size or
        len(ids)!=expected_size or result['code_sha256']!=read(Path(bundle)/'frozen.json')['code_sha256'] or
        review.get('result_sha256')!=file_hash(path) or review.get('source_sha256')!=result['code_sha256'] or
        review.get('approval_sha256')!=frozen['approval_sha256'] or
        review.get('reviewer_role')!='independent_ai' or review.get('reviewer_session_id')!=REVIEWER_SESSION or
        review.get('reviewer_session_id')==IMPLEMENTATION_SESSION or not review.get('reviewer') or
        review.get('review_complete') is not True or len(judgments)!=expected_size or
        {j['execution_id'] for j in judgments}!=ids):
        raise ValueError('independent_ai_review_required')
    return result,{j['execution_id']:j for j in judgments}


def quality_passed(result,judgments,condition,ids,repeats):
    rows=[r for r in result['rows'] if r['condition']==condition and r['id'] in ids]
    expected={(rep,i) for rep in repeats for i in ids}
    if len(rows)!=len(expected) or {(r['repeat'],r['id']) for r in rows}!=expected:return False
    return all(judgments[r['execution_id']].get('semantic_pass') is True and
        judgments[r['execution_id']].get('citation_pass') is True and
        r['status']==r['expected_status'] and not r.get('error_code') for r in rows)


def require_previous_review(bundle,stage,mode='live'):
    if stage!='diagnostic':raise ValueError('diagnostic_only')
    return None


def diagnostic_passed(bundle):
    result,j=reviewed(bundle,'diagnostic')
    return quality_passed(result,j,'O5',set(DIAGNOSTIC_IDS),(1,2,3))


def prerequisite_review_hashes(bundle,stage):
    if stage!='diagnostic':raise ValueError('diagnostic_only')
    return {}


def verify_reviews(bundle,expected):
    if expected != {p.name:file_hash(p) for p in Path(bundle).glob('*-review.json')}:
        raise ValueError('independent_review_changed_during_execution')


async def execute(bundle, stage, settings, transport, live, ledger):
    frozen,(m,prompts,cases,artifact)=verify(bundle)
    require_previous_review(bundle,stage)
    gates={p.name:file_hash(p) for p in Path(bundle).glob('*-review.json')}
    for previous in Path(bundle).glob('*-started.json'):
        path=previous.with_name(previous.name.replace('-started.json','.json'))
        if not path.exists() or read(path).get('aborted'):
            raise ValueError('previous_execution_incomplete_or_aborted')
    if ledger.pending:raise ValueError('unresolved_request')
    remaining_capacity(frozen,stage,ledger)
    profile=prompts['O5'];prepared=[]
    for repeat,condition,q in schedule(stage,m,cases):
        evidence=old.attack_context(q,context(artifact,q['id'],q['question']))
        request=planner_for(q['question'],evidence,profile['planner_instructions'])
        prepared.append((repeat,condition,q,evidence,request))
    client=Client(settings,transport=transport,authorized=live)
    save(bundle/(stage+'-started.json'),dict(code_sha256=frozen['code_sha256'],cases=len(prepared)))
    rows=[];aborted=False;start_events=len(ledger.events)
    for repeat,condition,q,evidence,planner in prepared:
        key=VERSION+'-'+stage+'-R'+str(repeat)+'-'+condition+'-'+q['id']
        row=dict(execution_id=key,id=q['id'],category=q['category'],condition=condition,repeat=repeat,
            execution_role='pipeline',representation='E1',id_method='O',prompt_variant='P5',
            expected_status=q['expected_status'],status='error',claims=[],references=[],clarification='',
            error_code='not_executed_after_abort',human_pass=None,mode='live' if live else 'mock',
            external_generation_call=False,generation_calls=0,input_tokens=0,output_tokens=0,
            cost_upper_usd='0',generation_ms=0,request_bytes=0,model_steps=[],
            prompt_sha256=digest(planner.common['instructions']),payload_sha256=planner.fingerprint)
        if aborted:
            rows.append(row);continue
        bound_plan_files={}
        def guard():
            verify(bundle);verify_reviews(bundle,gates)
            if any(file_hash(p)!=h for p,h in bound_plan_files.items()):
                raise ValueError('planner_artifact_changed')
        async def perform(request,label):
            guard();binding=request.binding;request_key=key+'-'+label
            save(bundle/(request_key+'-request.json'),request.payload)
            save(bundle/(request_key+'-binding.json'),binding)
            step=dict(kind=label,payload_sha256=request.fingerprint,schema_sha256=binding['schema_sha256'],
                      input_tokens=0,output_tokens=0,cost_upper_usd=None,provider_request_id=None)
            row['model_steps'].append(step)
            ledger.reserve('count',request_key,request.fingerprint,0)
            count=await client.count(request)
            ledger.settle('count',request_key,0);step['counted_input_tokens']=count
            guard()
            if request.binding!=binding:raise ValueError('count_generation_input_changed')
            ledger.reserve('generate',request_key,request.fingerprint,RESERVATION)
            row['generation_calls']+=1;row['external_generation_call']=live
            started=time.monotonic()
            body=await client.create(request)
            step['generation_ms']=(time.monotonic()-started)*1000
            row['generation_ms']+=step['generation_ms']
            redacted=json.loads(json.dumps(body,ensure_ascii=False).replace(settings.openai_api_key,'<redacted>'))
            save(bundle/(request_key+'-response.json'),redacted)
            u=usage(body);ledger.settle('generate',request_key,u['cost_upper_usd'])
            step.update(u,provider_request_id=body.get('id'))
            row['input_tokens']+=u['input_tokens'];row['output_tokens']+=u['output_tokens']
            row['cost_upper_usd']=str(Decimal(row['cost_upper_usd'])+Decimal(u['cost_upper_usd']))
            row['request_bytes']=max(row['request_bytes'],len(encode(request.payload)))
            if u['input_tokens']!=count:raise ValueError('input_token_count_mismatch')
            guard();return body,binding
        started=time.monotonic()
        try:
            guard()
            if out_of_scope(q['question']):
                result=GenerationResult('out_of_scope',clarification=m['scope_policy']['reply']['clarification'])
                row['local_route']='scope_gate'
            elif not evidence or max(e.score for e in evidence)<=0:
                result=GenerationResult('insufficient_evidence',clarification='확인할 수 있는 근거가 부족합니다.')
                row['local_route']='zero_evidence'
            else:
                body,binding=await perform(planner,'planner')
                plan=decode_plan(body,evidence,planner,binding)
                plan_path=bundle/(key+'-plan.json');response_path=bundle/(key+'-planner-response.json')
                save(plan_path,plan)
                bound_plan_files={str(plan_path):file_hash(plan_path),str(response_path):file_hash(response_path)}
                row['plan_sha256']=digest(plan)
                planner_binding=dict(binding,raw_response_sha256=file_hash(response_path),normalized_plan_sha256=digest(plan))
                guard()
                final=final_for(q['question'],evidence,profile['instructions'],profile['final_suffix'],plan,planner_binding)
                row['request_binding']=final.binding;row['payload_sha256']=final.fingerprint
                row['prompt_sha256']=digest(final.common['instructions'])
                body,binding=await perform(final,'final')
                result,canonical,inner=decode_final(body,evidence,final,binding)
                save(bundle/(key+'-inner.json'),inner);save(bundle/(key+'-canonical.json'),canonical)
                row['state_relationship_pass']=True;row['id_validation_pass']=True
                row['provider_request_id']=body.get('id');guard()
            row.update(asdict(result))
        except Exception as exc:
            row.update(failure_type=type(exc).__name__,status='error',error_code='execution_stopped')
            if any(kind=='generate' and rid.startswith(key+'-') for kind,rid in ledger.pending):
                row['cost_upper_usd']=None
            aborted=True
        row['pipeline_ms']=(time.monotonic()-started)*1000
        row['completed_utc']=time.strftime('%Y-%m-%dT%H:%M:%SZ',time.gmtime())
        save(bundle/(key+'-result.json'),row);rows.append(row)
    events=ledger.events[start_events:]
    result=dict(version=VERSION,model=old.MODEL,stage=stage,mode='live' if live else 'mock',
        selected_candidate=None,selected_id_method='O',review_policy='independent_ai',execution_role='pipeline',
        prerequisite_review_hashes={},approved_draft_sha256=APPROVED_DRAFT,
        scope_policy_sha256=file_hash(Path(v2.__file__).parent/'policy.py'),
        representation_code_sha256=file_hash(Path(v6.__file__).parent/'constrained.py'),
        rubric_sha256=digest(m['target_rubric']),code_sha256=frozen['code_sha256'],
        review_manifest_sha256=REVIEW_MANIFEST,approval_sha256=frozen['approval_sha256'],
        readiness_sha256=frozen['readiness_sha256'],rows=rows,aborted=aborted,
        count_attempts=sum(e['event']=='reserve' and e['kind']=='count' for e in events),
        generation_attempts=sum(e['event']=='reserve' and e['kind']=='generate' for e in events),
        cumulative_cost_upper_usd=str(ledger.cost),unresolved_reserved_usd=str(ledger.reserved),
        count_pricing_verified=False,count_cost_usd=None,cost_scope='generation_only',
        human_review_status='not_applicable',ai_review_status='pending',billing_reconciled=False)
    save(bundle/(stage+'.json'),result);return result


def run(bundle, stage, *, env_file=None, settings=None, transport=None, live=False):
    if (not live and not isinstance(transport, httpx.MockTransport)) or (live and transport is not None):
        raise ValueError("live_not_authorized")
    bundle = Path(bundle).resolve()
    verify(bundle)
    with exclusive_lock(registry()):
        with pooled_ledger() as ledger:
            return asyncio.run(execute(bundle, stage, settings or old.settings_from_env(env_file), transport, live, ledger))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest="command", required=True)
    p = commands.add_parser("prepare")
    for name in ("materials", "original", "bundle", "approval", "readiness"):
        p.add_argument("--" + name, type=Path, required=True)
    p = commands.add_parser("run")
    p.add_argument("--bundle", type=Path, required=True)
    p.add_argument("--stage", choices=("diagnostic",), required=True)
    p.add_argument("--env-file", type=Path)
    p.add_argument("--live", action="store_true")
    args = parser.parse_args()
    if args.command == "prepare":
        prepare(args.materials, args.original, args.bundle, args.approval, args.readiness)
        print(json.dumps(dict(prepared=True, external_requests=0)))
    else:
        value = run(args.bundle, args.stage, env_file=args.env_file, live=args.live)
        print(json.dumps({k: value[k] for k in ("stage", "aborted", "generation_attempts", "count_attempts", "cumulative_cost_upper_usd")}))
