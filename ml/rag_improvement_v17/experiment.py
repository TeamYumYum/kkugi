"""Frozen ablation with a review gate between screen and repeated diagnosis."""
import argparse
import asyncio
import json
from dataclasses import asdict
from pathlib import Path

import httpx

from ai.app.services.openai_service import encode
from ai.app.services.rag_evidence import digest
from ai.app.services.rag_output import GenerationResult
from ml.rag_generation import run_openai as old
from ml.rag_generation.ledger import exclusive_lock
from .adapter import decode, usage, request_for, Client, RESERVATION, MODEL
from ml.rag_improvement_v14 import experiment as v14
from ml.rag_improvement_v13_live import experiment as previous
from ml.rag_improvement_v14.budget import historical_hashes, locked_successor


ROOT = Path(__file__).resolve().parents[2]
BUNDLE = ROOT / 'plans/s4-improvement-v17-live'
PLAN = ROOT / 'plans/S15P31E101-502-S4-v17-plan.md'
REGISTRY = 'S15P31E101-502-s4-improvement-v17'
read, save, file_hash = old.read, old.save, old.file_hash

def code_hash():
    return digest(dict(previous=v14.code_hash(), files={p.name: file_hash(p) for p in sorted(Path(__file__).parent.glob('*.py'))}))

def inputs():
    frozen = previous.verify(ROOT / 'plans/s4-improvement-v13-live')
    return previous.previous.load_inputs(frozen['materials'], frozen['original'])

def schedule(stage, data, candidate=None):
    jobs = previous.schedule('diagnostic', data)
    if stage == 'screen':
        return [(c, rep, q, ev, route) for c in ('B',) for rep, q, ev, route in jobs if rep == 1]
    if stage == 'repeat' and candidate == 'B':
        return [(candidate, rep, q, ev, route) for rep, q, ev, route in jobs if rep in (2, 3)]
    raise ValueError('invalid_stage')

def prepare():
    data = inputs()
    root = old.authorization_root()
    registry = root / REGISTRY
    if BUNDLE.exists() or registry.exists():
        raise ValueError('execution_already_bound')
    history = historical_hashes(root)
    jobs = []
    for c, rep, q, ev, route in schedule('screen', data):
        req = request_for(q['question'], ev, c) if route == 'model' else None
        jobs.append(dict(condition=c, id=q['id'], repeat=rep, route=route, request_sha256=digest(req.payload) if req else None))
    frozen = dict(code_sha256=code_hash(), plan_sha256=file_hash(PLAN), history=history, jobs=jobs,
                  model=MODEL, reasoning='none', max_cumulative_calls=411, max_cumulative_counts=411,
                  generation_budget_usd='3', max_planned_calls=10, s5_authorized=False,
                  authorization_source='User request on 2026-11-06: hypotheses, experiments and resolution; existing remaining cap preserved',
                  destinations=['https://api.openai.com/v1/responses', 'https://api.openai.com/v1/responses/input_tokens'])
    BUNDLE.mkdir()
    registry.mkdir()
    save(BUNDLE / 'frozen.json', frozen)
    save(registry / 'binding.json', frozen)
    return frozen

def verify():
    frozen = read(BUNDLE / 'frozen.json')
    if (frozen != read(old.authorization_root() / REGISTRY / 'binding.json') or
            frozen['code_sha256'] != code_hash() or frozen['plan_sha256'] != file_hash(PLAN)):
        raise ValueError('frozen_execution_changed')
    return frozen

def approved_candidate(candidate):
    review = read(BUNDLE / 'screen-review.json')
    result = read(BUNDLE / 'screen.json')
    if review['result_sha256'] != file_hash(BUNDLE / 'screen.json') or result['aborted']:
        raise ValueError('review_binding_changed')
    eligible = []
    for c in ('B',):
        rows = [r for r in result['rows'] if r['condition'] == c]
        grades = review['conditions'][c]
        if len(rows) != 12 or set(grades) != {r['id'] for r in rows}:
            raise ValueError('incomplete_review')
        if all(r['status'] == r['expected_status'] and
               grades[r['id']]['meaning'] is True and grades[r['id']]['citation'] is True for r in rows):
            eligible.append(c)
    if not eligible or candidate != eligible[0]:
        raise ValueError('candidate_failed_screen')
    return file_hash(BUNDLE / 'screen-review.json')

async def execute(stage, candidate, data, client, ledger, guard, bundle, *, live):
    jobs = schedule(stage, data, candidate)
    needed = sum(route == 'model' for _, _, _, _, route in jobs)
    if ledger.pending or ledger.calls + needed > 411 or ledger.counts + needed > 411:
        raise ValueError('insufficient_stage_capacity')
    save(bundle / (stage + '-started.json'), dict(rows=len(jobs), calls=needed))
    rows = []
    aborted = False
    for c, rep, q, ev, route in jobs:
        key = f'v17-{stage}-{c}-R{rep}-{q["id"]}'
        row = dict(execution_id=key, condition=c, repeat=rep, id=q['id'], question=q['question'],
                   expected_status=q['expected_status'], category=q['category'], route=route,
                   status='error', error_code='not_executed_after_abort', quality_pass=None)
        rows.append(row)
        if aborted:
            continue
        try:
            guard()
            if route != 'model':
                status = 'out_of_scope' if route == 'scope_gate' else 'insufficient_evidence'
                clarification = data[0]['scope_policy']['reply']['clarification'] if route == 'scope_gate' else '확인할 수 있는 근거가 부족합니다.'
                result = GenerationResult(status, clarification=clarification)
            else:
                req = request_for(q['question'], ev, c)
                binding = req.binding
                save(bundle / (key + '-request.json'), req.payload)
                save(bundle / (key + '-evidence.json'), [asdict(e) for e in ev])
                request_hash = file_hash(bundle / (key + '-request.json'))
                ledger.reserve('count', key, req.fingerprint, 0)
                counted = await client.count(req)
                ledger.settle('count', key, 0)
                guard()
                if req.binding != binding or file_hash(bundle / (key + '-request.json')) != request_hash:
                    raise ValueError('request_changed_after_count')
                ledger.reserve('generate', key, req.fingerprint, RESERVATION)
                body = await client.create(req)
                save(bundle / (key + '-response.json'), body)
                u = usage(body)
                ledger.settle('generate', key, u['cost_upper_usd'])
                row.update(u, counted_input_tokens=counted, request_bytes=len(encode(req.payload)),
                           request_sha256=request_hash, response_sha256=file_hash(bundle / (key + '-response.json')))
                if counted != u['input_tokens']:
                    raise ValueError('input_token_count_mismatch')
                guard()
                result, canonical, raw = decode(body, ev, req, binding)
                save(bundle / (key + '-decoded.json'), canonical)
            row.update(asdict(result), error_code=None)
            guard()
        except Exception as exc:
            row.update(status='error', error_code='execution_stopped', failure_type=type(exc).__name__)
            message = str(exc)
            if len(message) < 80 and message.replace('_', '').isalnum():
                row['validation_code'] = message
            aborted = True
        save(bundle / (key + '-result.json'), row)
        print(json.dumps(dict(id=q['id'], condition=c, repeat=rep, status=row['status']), ensure_ascii=True), flush=True)
    result = dict(stage=stage, rows=rows, aborted=aborted, mode='live' if live else 'mock',
                  cumulative_calls=ledger.calls, cumulative_counts=ledger.counts, cumulative_generation_usd=str(ledger.cost),
                  pending=len(ledger.pending), reserved_usd=str(ledger.reserved),
                  quality_pass=None, review='pending_primary_session_review', count_pricing_verified=False,
                  billing_reconciled=False, s4_complete=False, s5_authorized=False)
    save(bundle / (stage + '.json'), result)
    return result

def run(stage, candidate=None, *, env_file=None, transport=None, live=False):
    if (live and transport is not None) or (not live and not isinstance(transport, httpx.MockTransport)):
        raise ValueError('live_not_authorized')
    frozen = verify()
    review_hash = approved_candidate(candidate) if stage == 'repeat' else None
    data = inputs()
    schedule(stage, data, candidate)
    registry = old.authorization_root() / REGISTRY
    with exclusive_lock(registry):
        if (BUNDLE / (stage + '-started.json')).exists():
            raise ValueError('execution_already_started')
        with locked_successor(old.authorization_root(), frozen['history']) as ledger:
            def guard():
                if verify() != frozen:
                    raise ValueError('frozen_execution_changed')
                if review_hash and file_hash(BUNDLE / 'screen-review.json') != review_hash:
                    raise ValueError('review_changed')
                previous.verify(ROOT / 'plans/s4-improvement-v13-live')
                ledger.verify()
            settings = old.settings_from_env(env_file)
            client = Client(settings, transport=transport, authorized=live)
            return asyncio.run(execute(stage, candidate, data, client, ledger, guard, BUNDLE, live=live))

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('command', choices=['prepare', 'screen', 'repeat'])
    parser.add_argument('--candidate', choices=['B'])
    parser.add_argument('--env-file', type=Path)
    parser.add_argument('--live', action='store_true')
    args = parser.parse_args()
    if args.command == 'prepare':
        prepare()
        print('prepared')
    else:
        result = run(args.command, args.candidate, env_file=args.env_file, live=args.live)
        print(json.dumps({k: v for k, v in result.items() if k != 'rows'}))
