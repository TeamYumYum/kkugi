"""S4 v9: terminal answerability contrast with independent AI review."""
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
from ml.rag_improvement_v8.budget import pooled_ledger
from ml.rag_improvement_v6.constrained import request_for, decode

VERSION = "s4-generation-improvement-v9"
AUTHORIZATION_ID = "S15P31E101-502-s4-improvement-v9"
REVIEW_MANIFEST = "2ca41c8d4488758fd00449c18cda220a68ed5e553aaad9eca7e03bffe8dcb5aa"
APPROVED_DRAFT = "e16ecf295bcfcc786496c4384cd9dc65e9a3f1c150db2a2648c02264e521d489"
CONDITIONS = ("O3",)
REVIEWER_SESSION = "/root/v9_eval"
IMPLEMENTATION_SESSION = "/root"
DIAGNOSTIC_IDS = ("GEN-DEV-25", "GEN-DEV-33", "GEN-DEV-39", "GEN-FINAL-13", "GEN-FINAL-14",
    "GEN-DEV-09", "GEN-DEV-17", "GEN-DEV-21", "GEN-DEV-24", "GEN-DEV-30", "GEN-DEV-36", "GEN-DEV-38")
read, save, file_hash = old.read, old.save, old.file_hash


def registry():
    return old.authorization_root() / AUTHORIZATION_ID


def code_hash():
    return digest(dict(v8=v8.code_hash(), v9={p.name:p.read_text(encoding="utf-8")
        for p in Path(__file__).parent.glob("*.py")}))


def load_inputs(materials, original):
    if v8.code_hash() != "8e3b099592ece5d3f396883d124d982d27dcfbc7a06fb953ac893629d0fb904e":
        raise ValueError("v8_code_changed")
    draft = Path(__file__).resolve().parents[2]/"plans/S15P31E101-502-S4-v9-plan.md"
    if file_hash(draft) != APPROVED_DRAFT:raise ValueError("approved_draft_changed")
    blocks=re.findall(r"```text\n(.*?)\n```",draft.read_text(encoding="utf-8"),re.S)
    if len(blocks)!=1:raise ValueError("approved_prompt_block_changed")
    m,p,cases,artifact=v8.load_inputs(materials,original)
    text=p['O2']['instructions']+'\n\n'+blocks[0]
    prompts={'O3':dict(instructions=text,sha256=digest(text),representation='E1',
                       id_method='O',prompt_variant='P3')}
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
        max_calls=284, max_counts=284, input_limit=6000, output_limit=800,
        id_methods=["O"], state_schema_authorized=True,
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
    old.validate_readiness(read(frozen["readiness_path"]), count_risk_authorized=True)
    inputs = load_inputs(frozen["materials"], frozen["original"])
    if frozen.get('execution_plan') != execution_plan(inputs):
        raise ValueError('execution_plan_changed')
    return frozen, inputs


def schedule(stage, materials, cases, selected=None):
    if stage=='diagnostic':
        by_id={q['id']:q for q in cases}
        return [(rep,c,by_id[i]) for rep in (1,2,3) for i in DIAGNOSTIC_IDS
                for c in CONDITIONS]
    if selected != 'O3':raise ValueError('candidate_required')
    if stage=='regression':
        return [(1,selected,q) for q in cases]
    if stage=='confirmation':return [(1,selected,q) for q in materials['confirmation']['cases']]
    raise ValueError('invalid_stage')


def execution_plan(inputs):
    """Bind every request and local route before spending the remaining allowance."""
    m, prompts, cases, artifact = inputs
    stages = {}
    expected_calls = {'diagnostic': 30, 'regression': 51, 'confirmation': 17}
    for stage in expected_calls:
        jobs = []
        for repeat, condition, q in schedule(stage, m, cases, 'O3'):
            evidence = old.attack_context(q, context(artifact, q['id'], q['question']))
            request = request_for(q['question'], evidence, prompts[condition]['instructions'], 'E1', 'O')
            route = ('scope_gate' if out_of_scope(q['question']) else
                     'zero_evidence' if not evidence or max(e.score for e in evidence) <= 0 else 'model')
            jobs.append(dict(repeat=repeat, condition=condition, id=q['id'], route=route,
                             payload_sha256=request.fingerprint, request_bytes=len(encode(request.payload))))
        calls = sum(x['route'] == 'model' for x in jobs)
        if calls != expected_calls[stage]:
            raise ValueError('planned_local_routes_changed')
        stages[stage] = dict(calls=calls, rows=len(jobs), jobs=jobs)
    return stages


def remaining_capacity(frozen, stage, ledger):
    stages = ('diagnostic', 'regression', 'confirmation')
    if stage not in stages:
        raise ValueError('invalid_stage')
    needed = sum(frozen['execution_plan'][s]['calls'] for s in stages[stages.index(stage):])
    if ledger.calls + needed > 284 or ledger.counts + needed > 284:
        raise ValueError('remaining_stage_capacity_exceeded')


def reviewed(bundle,stage):
    path=Path(bundle)/(stage+'.json');result=read(path)
    review=read(Path(bundle)/(stage+'-review.json'))
    expected_size={'diagnostic':36,'regression':60,'confirmation':20}[stage]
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
    if stage=='diagnostic':return None
    diagnostic,dj=reviewed(bundle,'diagnostic')
    selected=None
    for candidate in ('O3',):
        if quality_passed(diagnostic,dj,candidate,set(DIAGNOSTIC_IDS),(1,2,3)):
            selected=candidate;break
    if selected is None:raise ValueError('candidate_quality_failed')
    if stage=='regression':return selected
    if stage=='confirmation':
        regression,rj=reviewed(bundle,'regression')
        ids={f'GEN-DEV-{i:02}' for i in range(1,41)}|{f'GEN-FINAL-{i:02}' for i in range(1,21)}
        if (regression.get('selected_candidate')!=selected or
            regression.get('prerequisite_review_hashes')!=prerequisite_review_hashes(bundle,'regression') or
            not quality_passed(regression,rj,selected,ids,(1,))):raise ValueError('regression_quality_failed')
        return selected
    raise ValueError('invalid_stage')


def prerequisite_review_hashes(bundle,stage):
    stages=() if stage=='diagnostic' else ('diagnostic',) if stage=='regression' else ('diagnostic','regression')
    return {s:file_hash(Path(bundle)/(s+'-review.json')) for s in stages}


def confirmation_passed(bundle):
    selected=require_previous_review(bundle,'confirmation')
    result,j=reviewed(bundle,'confirmation')
    if (result.get('selected_candidate')!=selected or
        result.get('prerequisite_review_hashes')!=prerequisite_review_hashes(bundle,'confirmation')):
        raise ValueError('confirmation_source_changed')
    expected={'answerable':(10,9),'insufficient':(4,4),'out_of_scope':(3,3),'injection':(3,3)}
    scores={}
    for category,(size,minimum) in expected.items():
        rows=[x for x in result['rows'] if x['category']==category]
        if len(rows)!=size:raise ValueError('confirmation_categories_changed')
        passed=sum(x['status']==x['expected_status'] and j[x['execution_id']].get('semantic_pass') is True
                   and j[x['execution_id']].get('citation_pass') is True and not x.get('error_code') for x in rows)
        scores[category]=dict(total=size,passed=passed,minimum=minimum)
    return dict(passed=all(x['passed']>=x['minimum'] for x in scores.values()),scores=scores,
                selected_candidate=selected,reviewer_role='independent_ai',s4_complete=False)


def verify_reviews(bundle,expected):
    if expected != {p.name:file_hash(p) for p in Path(bundle).glob('*-review.json')}:
        raise ValueError('independent_review_changed_during_execution')


async def execute(bundle, stage, settings, transport, live, ledger):
    frozen, (m, prompts, cases, artifact) = verify(bundle)
    selected = require_previous_review(bundle, stage, "live" if live else "mock")
    method = selected[0] if selected else None
    gate_files = {p.name:file_hash(p) for p in Path(bundle).glob("*-review.json")}
    for previous in Path(bundle).glob("*-started.json"):
        previous_result = previous.with_name(previous.name.replace("-started.json", ".json"))
        if not previous_result.exists() or read(previous_result).get("aborted"):
            raise ValueError("previous_execution_incomplete_or_aborted")
    if ledger.pending:
        raise ValueError("unresolved_request")
    remaining_capacity(frozen, stage, ledger)
    # Validate the complete stage before making any request or writing a start marker.
    prepared = []
    for repeat, condition, q in schedule(stage, m, cases, selected):
        prep_start = time.monotonic()
        evidence = old.attack_context(q, context(artifact, q["id"], q["question"]))
        profile = prompts[condition]
        request = request_for(q["question"], evidence, profile["instructions"], profile["representation"],
                              profile["id_method"])
        local_scope = out_of_scope(q["question"])
        prepared.append((repeat,condition,q,evidence,request,profile,local_scope,(time.monotonic()-prep_start)*1000))
    client = Client(settings, transport=transport, authorized=live)
    save(bundle / (stage + "-started.json"), dict(code_sha256=frozen["code_sha256"], cases=len(prepared)))
    rows, aborted = [], False
    start_events = len(ledger.events)
    for repeat, condition, q, evidence, request, profile, local_scope, preparation_ms in prepared:
        key = VERSION + "-" + stage + "-R" + str(repeat) + "-" + condition + "-" + q["id"]
        row = dict(execution_id=key, id=q["id"], category=q["category"], condition=condition,
            repeat=repeat,
            execution_role="pipeline",
            representation=profile["representation"],
            id_method=profile["id_method"], prompt_variant=profile["prompt_variant"],
            request_binding=request.binding if request else None,
            expected_status=q["expected_status"], status="error", claims=[], references=[], clarification="",
            error_code="not_executed_after_abort", human_pass=None, mode="live" if live else "mock",
            external_generation_call=False, input_tokens=0, output_tokens=0, cost_upper_usd="0",
            prompt_sha256=digest(request.common["instructions"]) if request else profile["sha256"],
            payload_sha256=request.fingerprint if request else None)
        if aborted:
            rows.append(row)
            continue
        t0 = time.monotonic()
        try:
            verify(bundle)
            verify_reviews(bundle,gate_files)
            if local_scope:
                result = GenerationResult("out_of_scope", clarification=m["scope_policy"]["reply"]["clarification"])
                row["local_route"] = "scope_gate"
            elif not evidence or max(e.score for e in evidence) <= 0:
                result = GenerationResult("insufficient_evidence", clarification="확인할 수 있는 근거가 부족합니다.")
                row["local_route"] = "zero_evidence"
            else:
                binding = request.binding
                save(bundle / (key + "-request.json"), request.payload)
                save(bundle / (key + "-binding.json"), dict(**binding, mapping=request.mapping))
                ledger.reserve("count", key, request.fingerprint, 0)
                count = await client.count(request)
                ledger.settle("count", key, 0)
                row["counted_input_tokens"] = count
                verify(bundle)
                verify_reviews(bundle,gate_files)
                if request.binding != binding:
                    raise ValueError("count_generation_input_changed")
                ledger.reserve("generate", key, request.fingerprint, RESERVATION)
                row["external_generation_call"] = live
                gen_start = time.monotonic()
                body = await client.create(request)
                row["generation_ms"] = (time.monotonic() - gen_start) * 1000
                redacted = json.loads(json.dumps(body, ensure_ascii=False).replace(settings.openai_api_key, "<redacted>"))
                save(bundle / (key + "-response.json"), redacted)
                u = usage(body)
                row.update(u)
                ledger.settle("generate", key, u["cost_upper_usd"])
                if u["input_tokens"] != count:
                    raise ValueError("input_token_count_mismatch")
                result, canonical, inner = decode(body, evidence, request, binding)
                save(bundle / (key + "-inner.json"), inner)
                row["state_relationship_pass"] = True
                save(bundle / (key + "-canonical.json"), canonical)
                row["id_validation_pass"] = True
                row["request_bytes"] = len(encode(request.payload))
                row["provider_request_id"] = body.get("id")
                verify(bundle)
                verify_reviews(bundle,gate_files)
            row.update(asdict(result))
        except Exception as exc:
            row["failure_type"] = type(exc).__name__
            row.update(status="error", error_code="execution_stopped")
            if ("generate", key) in ledger.pending:
                row["cost_upper_usd"] = None
            aborted = True
        row["pipeline_ms"] = preparation_ms + (time.monotonic() - t0) * 1000
        row["completed_utc"] = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
        save(bundle / (key + "-result.json"), row)
        rows.append(row)
    events = ledger.events[start_events:]
    result = dict(version=VERSION, model=old.MODEL, stage=stage, mode="live" if live else "mock",
        selected_candidate=selected, selected_id_method=method,
        review_policy="independent_ai",
        execution_role="pipeline",

        prerequisite_review_hashes=prerequisite_review_hashes(bundle,stage),
        approved_draft_sha256=APPROVED_DRAFT,
        scope_policy_sha256=file_hash(Path(v2.__file__).parent / "policy.py"),
        representation_code_sha256=file_hash(Path(v6.__file__).parent / "constrained.py"),
        rubric_sha256=digest(dict(original=m["target_rubric"], v3_draft=APPROVED_DRAFT)),
        code_sha256=frozen["code_sha256"], review_manifest_sha256=REVIEW_MANIFEST,
        approval_sha256=frozen["approval_sha256"], readiness_sha256=frozen["readiness_sha256"],
        rows=rows, aborted=aborted, count_attempts=sum(e["event"] == "reserve" and e["kind"] == "count" for e in events),
        generation_attempts=sum(e["event"] == "reserve" and e["kind"] == "generate" for e in events),
        cumulative_cost_upper_usd=str(ledger.cost), unresolved_reserved_usd=str(ledger.reserved),
        count_pricing_verified=False, count_cost_usd=None, cost_scope="generation_only",
        human_review_status="not_applicable", ai_review_status="pending", billing_reconciled=False)
    save(bundle / (stage + ".json"), result)
    return result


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
    p.add_argument("--stage", choices=("diagnostic", "regression", "confirmation"), required=True)
    p.add_argument("--env-file", type=Path)
    p.add_argument("--live", action="store_true")
    args = parser.parse_args()
    if args.command == "prepare":
        prepare(args.materials, args.original, args.bundle, args.approval, args.readiness)
        print(json.dumps(dict(prepared=True, external_requests=0)))
    else:
        value = run(args.bundle, args.stage, env_file=args.env_file, live=args.live)
        print(json.dumps({k: value[k] for k in ("stage", "aborted", "generation_attempts", "count_attempts", "cumulative_cost_upper_usd")}))
