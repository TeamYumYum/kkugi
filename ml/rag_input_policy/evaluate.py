"""Offline route/replay experiment. Never constructs a provider client."""
import argparse
from dataclasses import asdict
from pathlib import Path

from ai.app.services.rag_output import GenerationResult
from ml.rag_generation import run_openai as old
from ml.rag_generation.artifacts import context
from ml.rag_improvement_v14 import experiment as base
from ml.rag_improvement_v6.constrained import decode
from .policy import ReferenceIndex, select, answer_or_fallback


def evaluate():
    base.verify()
    data = base.inputs()
    materials, _, cases, artifact = data
    index = ReferenceIndex(artifact['corpus'], artifact['chunks'])
    prior = old.read(base.BUNDLE/'screen.json')
    review = old.read(base.BUNDLE/'screen-review.json')
    if old.file_hash(base.BUNDLE/'screen.json') != review['result_sha256']:
        raise ValueError('baseline_review_changed')
    cache = {r['id']: r for r in prior['rows'] if r['condition'] == 'B'}
    rows = []
    for condition, rep, case, ev, route in base.schedule('screen', data):
        if condition != 'B':
            continue
        key, question = case['id'], case['question']
        row = dict(id=key, question=question, expected_status=case['expected_status'],
                   source='new_local_request', quality_pass=None, new_generation_calls=0)
        def fallback(q, evidence):
            if route == 'scope_gate':
                row['source'] = 'existing_local_scope'
                return GenerationResult('out_of_scope', clarification=materials['scope_policy']['reply']['clarification'])
            if route != 'model':
                raise ValueError('unexpected_baseline_route')
            # Reuse only the exact v14-B provider response to the same request.
            previous = cache[key]
            prefix = base.BUNDLE/previous['execution_id']
            request = base.request_for(q, evidence, 'B')
            request_path, response_path = Path(str(prefix)+'-request.json'), Path(str(prefix)+'-response.json')
            if (request.payload != old.read(request_path) or old.file_hash(request_path) != previous['request_sha256']
                    or old.file_hash(response_path) != previous['response_sha256']):
                raise ValueError('fallback_replay_mismatch')
            row.update(source='cached_model_response', baseline_response_sha256=previous['response_sha256'])
            return decode(old.read(response_path), evidence, request, request.binding)[0]
        result = answer_or_fallback(question, ev, index, fallback)
        decision = select(question, ev, index)
        if decision:
            row.update(kind=decision.kind, sufficient_paths=decision.paths)
        row.update(asdict(result))
        rows.append(row)
    # Only the known development split is audited here. No final holdout or
    # confirmation questions are used to tune the router or estimate live quality.
    dev = []
    for q in cases:
        if not q['id'].startswith('GEN-DEV-'):
            continue
        ev = old.attack_context(q, context(artifact, q['id'], q['question']))
        decision = select(q['question'], ev, index)
        dev.append(dict(id=q['id'], expected_status=q['expected_status'], kind=decision.kind if decision else None))
    local = [r for r in dev if r['kind']]
    return dict(rows=rows, development_rows=dev, development_size=len(dev), development_intercepted=len(local),
                development_wrong_status_intercepts=[r['id'] for r in local if r['expected_status'] != 'insufficient_evidence'],
                baseline_sha256=review['result_sha256'], baseline_review_sha256=old.file_hash(base.BUNDLE/'screen-review.json'),
                policy_sha256=old.file_hash(Path(__file__).with_name('policy.py')),
                new_api_calls=0, new_count_calls=0, production_connected=False, independent_quality_review=False)

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--output', required=True, type=Path)
    args = parser.parse_args()
    report = evaluate()
    old.save(args.output, report)
    print({k:v for k,v in report.items() if k not in ('rows','development_rows')})
