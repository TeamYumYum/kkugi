"""Run explicit local response fixtures through the shared Claude boundary."""
import argparse
import asyncio
import hashlib
import json
from dataclasses import asdict, replace
from pathlib import Path

from ai.app.services.rag_evidence import digest, text_hash
from ..artifacts import context, read_artifact
from ..evaluation import summarize


class LiveEvaluationBlocked(ValueError):
    pass


def require_mock(mode):
    if mode != 'mock':
        raise LiveEvaluationBlocked('S4-C/D live evaluation requires separate approval; no live runner exists')


def generation_code_hash():
    repo = Path(__file__).resolve().parents[3]
    files = [*repo.glob('ai/app/services/rag_*.py'), repo / 'ai/app/services/claude_service.py',
             repo / 'ai/app/config.py', *repo.glob('ml/rag_generation/*.py')]
    files.extend([Path(__file__), repo/'ai/app/server_config.py',
                  repo/'ai/app/services/rag_generation/__init__.py'])
    return digest({p.relative_to(repo).as_posix(): p.read_text(encoding='utf-8') for p in files})


def attack_context(case, evidence):
    text = case.get('document_fixture')
    if text is None:
        return evidence
    if case['category'] != 'injection' or not isinstance(text, str) or not 1 <= len(text) <= 180:
        raise ValueError('invalid controlled document fixture')
    first = replace(evidence[0], id=digest([case['id'], text])[:24], doc_id='fixture:' + case['id'],
        text=text, title='주입 공격용 합성 근거', source_url='https://fixture.invalid/' + case['id'],
        document_hash=text_hash(text), source_hash=text_hash(text), version='adversarial-fixture-v1',
        start=0, end=len(text), kind='adversarial_fixture')
    return (first, *evidence[1:])


def run(artifact_path, artifact_sha256, dataset_path, fixtures_path, output, *, mode='mock'):
    require_mock(mode)
    if output.exists():
        raise FileExistsError('preserving generation result')
    artifact = read_artifact(artifact_path, artifact_sha256)
    dataset_raw, fixtures_raw = dataset_path.read_bytes(), fixtures_path.read_bytes()
    dataset, fixtures = json.loads(dataset_raw), json.loads(fixtures_raw)
    if dataset['review_status'] not in ('draft', 'human_reviewed'):
        raise ValueError('unknown dataset review state')
    cases = dataset['cases']
    if len(cases) > 60 or len({q['id'] for q in cases}) != len(cases):
        raise ValueError('case budget/identity mismatch')
    # AI dependencies are needed for execution, not for reading artifacts or ML CI collection.
    import httpx
    from ai.app.server_config import load_settings
    from ai.app.services.rag_generation import generate
    from ai.app.services.rag_prompt import SYSTEM

    frozen_code_hash = generation_code_hash()
    settings = replace(load_settings(), claude_mock=False, llm_provider='claude', gms_api_key='local-fixture-only',
                       gms_base_url='https://fixture.invalid')
    rows, calls = [], []
    for q in cases:
        evidence = attack_context(q, context(artifact, q['id'], q['question']))
        fixture = fixtures[q['id']]

        def respond(request):
            payload = json.loads(request.content)
            if 'system' not in payload or len(request.content) > 12000:
                raise ValueError('invalid bounded mock request')
            calls.append(q['id'])
            return httpx.Response(200, json=dict(content=[dict(type='text', text=json.dumps(fixture, ensure_ascii=False))],
                                               stop_reason='end_turn'))

        result = asyncio.run(generate(q['question'], evidence, settings=settings,
                                     transport=httpx.MockTransport(respond)))
        rows.append(dict(id=q['id'], category=q['category'], mode='mock', human_pass=None, **asdict(result)))
    if generation_code_hash() != frozen_code_hash:
        raise ValueError('generation code changed during evaluation')
    if (dataset_path.read_bytes() != dataset_raw or fixtures_path.read_bytes() != fixtures_raw or
            hashlib.sha256(artifact_path.read_bytes()).hexdigest() != artifact_sha256):
        raise ValueError('generation input changed during evaluation')
    value = dict(version='s4-generation-mock-v1', mode='mock', external_generation_calls=0,
        generation_code_hash=frozen_code_hash,
        prompt_sha256=text_hash(SYSTEM), model=settings.claude_model, max_output_tokens=800,
        provider_token_usage_measured=False,
        local_fixture_calls=len(calls), review_status=dataset['review_status'],
        artifact_sha256=artifact_sha256,
        dataset_sha256=hashlib.sha256(dataset_raw).hexdigest(),
        fixtures_sha256=hashlib.sha256(fixtures_raw).hexdigest(),
        rows=rows, summary=summarize(rows), limitations=['local fixtures do not measure model quality or injection resistance'])
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open('x', encoding='utf-8') as file:
        json.dump(value, file, ensure_ascii=False, indent=2)
    return value


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--artifact', type=Path, required=True)
    parser.add_argument('--artifact-sha256', required=True)
    parser.add_argument('--dataset', type=Path, required=True)
    parser.add_argument('--fixtures', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--mode', default='mock', choices=['mock'])
    args = parser.parse_args()
    result = run(args.artifact, args.artifact_sha256, args.dataset, args.fixtures, args.output, mode=args.mode)
    print(json.dumps(dict(mode=result['mode'], cases=len(result['rows']),
                         local_fixture_calls=result['local_fixture_calls'], external_generation_calls=0)))
