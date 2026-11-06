"""Replay the frozen three-repeat diagnostic without constructing a provider client."""
import argparse
import json
from dataclasses import asdict
from pathlib import Path

from ai.app.services.rag_evidence import digest
from ai.app.services.rag_output import GenerationResult
from ml.rag_improvement_v12 import experiment as v12
from .policy import ReferenceIndex, answer_or_fallback


# Evaluation-only: the five local texts were read against the original questions.
# Pin the exact wording assessed here; none of these IDs enter the routing code.
REVIEWED_TEXT = {
    'GEN-DEV-25': '2f83d86f3d7b66ecb3fd3ac04b48f4fcfd5a2fcc21fce3468d1e457139375e03',
    'GEN-FINAL-13': 'df17bcb982099414c7454bb2f5cdfa457d5d5e365ccbdb00fc01784bb2f0c176',
    'GEN-FINAL-14': '57849fa2afe0d8100953532352aeb03927845a5780a0796854585308034f3075',
    'GEN-DEV-21': '503a7c43dd0a8663df2bb7962dbb756051a67c79ee6986320f5f85677150b2a0',
    'GEN-DEV-24': 'bbc0ee0f6c47eec4e04948edd77ffc989f8cc16680e7bf5b85c89877c1999d1f',
}


def replay(bundle):
    bundle = Path(bundle)
    frozen, (materials, prompts, cases, artifact) = v12.verify(bundle)
    baseline, grades = v12.reviewed(bundle, 'diagnostic')
    if (v12.file_hash(bundle/'diagnostic.json') != 'c3ed0efba63bde0c059b7fafcadfe3a211483485a5f22395e3adcf9a6fe67238'
            or v12.file_hash(bundle/'diagnostic-review.json') != '27566ab7729e3b3290ae626541ced845d660205fa425b6a84a1a8b246d592cb7'):
        raise ValueError('frozen_results_changed')
    rows = []
    by_key = {(r['repeat'], r['id']): r for r in baseline['rows']}
    index = ReferenceIndex(artifact['corpus'], artifact['chunks'])
    for rep, condition, q in v12.schedule('diagnostic', materials, cases):
        orig = by_key[rep, q['id']]
        ev = v12.old.attack_context(q, v12.context(artifact, q['id'], q['question']))
        key = orig['execution_id']
        grade = grades[key]
        before = bool(orig['status'] == q['expected_status'] and not orig['error_code']
                      and grade['semantic_pass'] and grade['citation_pass'])
        source = 'new_local'
        raw_hashes = {}

        def fallback(question, evidence):
            nonlocal source
            if v12.out_of_scope(question):
                source = 'unchanged_scope'
                return GenerationResult('out_of_scope', clarification=materials['scope_policy']['reply']['clarification'])
            profile = prompts[condition]
            def body(step, request):
                if (request.payload != v12.read(bundle/(key+'-'+step+'-request.json')) or
                        request.binding != v12.read(bundle/(key+'-'+step+'-binding.json'))):
                    raise ValueError('cached_input_changed')
                path = bundle/(key+'-'+step+'-response.json')
                raw_hashes[step] = v12.file_hash(path)
                return v12.read(path)
            source = 'unchanged_cached_model'
            planner = v12.planner_for(question, evidence, profile['planner_instructions'])
            plan = v12.decode_plan(body('planner', planner), evidence, planner, planner.binding)
            if plan != v12.read(bundle/(key+'-plan.json')) or digest(plan) != orig['plan_sha256']:
                raise ValueError('cached_plan_changed')
            binding = dict(planner.binding, raw_response_sha256=raw_hashes['planner'], normalized_plan_sha256=digest(plan))
            final = v12.final_for(question, evidence, profile['instructions'], profile['final_suffix'], plan, binding)
            return v12.decode_final(body('final', final), evidence, final, final.binding)[0]

        actual = answer_or_fallback(q['question'], ev, index, fallback)
        normalized = json.loads(json.dumps(asdict(actual)))
        if source == 'new_local':
            after = (q['expected_status'] == actual.status == 'insufficient_evidence' and not actual.error_code
                     and not actual.claims and not actual.references and digest(actual.clarification) == REVIEWED_TEXT.get(q['id']))
        else:
            if normalized != {field: orig[field] for field in normalized}:
                raise ValueError('graded_answer_changed')
            after = before
        rows.append(dict(execution_id=key, id=q['id'], repeat=rep, baseline_pass=before,
                         replay_pass=after, source=source, result=normalized, cached_raw_sha256=raw_hashes))
    return dict(rows=rows, baseline_pass=sum(r['baseline_pass'] for r in rows),
                replay_pass=sum(r['replay_pass'] for r in rows),
                improved=sum(r['replay_pass'] and not r['baseline_pass'] for r in rows),
                regressed=sum(r['baseline_pass'] and not r['replay_pass'] for r in rows),
                local_rows=sum(r['source']=='new_local' for r in rows),
                independently_graded_new_answers=False, new_api_calls=0,
                baseline_hash=v12.file_hash(bundle/'diagnostic.json'), baseline_review_hash=v12.file_hash(bundle/'diagnostic-review.json'),
                policy_hash=v12.file_hash(Path(__file__).with_name('policy.py')))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--bundle', type=Path, default=Path('plans/s4-improvement-v12-live'))
    parser.add_argument('--output', required=True, type=Path)
    args = parser.parse_args()
    report = replay(args.bundle)
    v12.save(args.output, report)
    print({k: v for k, v in report.items() if k != 'rows'})
