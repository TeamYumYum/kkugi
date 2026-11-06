"""Evaluate local routing with fixed synthetic questions and no provider client."""
import argparse
from collections import Counter
from dataclasses import asdict, replace
import hashlib
import importlib.util
import json
from pathlib import Path
from unittest.mock import patch
import socket

import httpx

from ai.app.services.rag_evidence import evidence_from_chunk
from ml.rag_generation.artifacts import read_artifact
from . import policy

ROOT = Path(__file__).resolve().parents[2]
QUESTIONS = Path(__file__).parent/'tests/fixtures/new_questions.json'
QUESTIONS_SHA256 = 'df493ed4f6efd9d8c54bcb98e6fe4bba7bcc9d0947483ec67bb1d69d349cb89c'


def load_questions(path=QUESTIONS):
    raw = Path(path).read_bytes()
    if hashlib.sha256(raw).hexdigest() != QUESTIONS_SHA256:
        raise ValueError('new_questions_changed')
    return json.loads(raw)


def load_reference():
    directory = ROOT/'plans/s4-generation-reviewed-v1'
    # Verify the frozen input without loading any provider or authorization.
    manifest = json.loads((directory/'manifest.json').read_bytes())
    return read_artifact(directory/'retrieval.json', manifest['files']['retrieval.json'])


def reference_context(artifact):
    documents = {d['id']: d for d in artifact['corpus']['documents']}
    # The router checks which collection supplied the evidence, not relevance.
    # This neutral context deliberately does not reuse original query rankings.
    return tuple(evidence_from_chunk(c, documents[c['doc_id']], 1.0) for c in artifact['chunks'][:5])


def assess(module, case, evidence, reference, requirements):
    calls = []
    marker = object()
    def fallback(question, received):
        calls.append((question, received))
        return marker
    actual = module.answer_or_fallback(case['question'], evidence, reference, fallback,
                                      extra_context=case.get('extra_context', False))
    decision = module.select(case['question'], evidence, reference, extra_context=case.get('extra_context', False))
    expected = case['expected']
    source = 'fallback' if actual is marker else 'local'
    error = None
    if expected == 'fallback':
        if source != 'fallback':
            error = 'incorrect_intercept'
        elif calls != [(case['question'], evidence)]:
            error = 'fallback_contract'
    elif source == 'fallback':
        error = 'missed_clarification'
    elif (decision is None or decision.kind != expected or actual.status != 'insufficient_evidence'
          or actual.claims or actual.references or actual.error_code or calls):
        error = 'invalid_local_result'
    else:
        paths = requirements[expected]
        if (actual.clarification != decision.answer().clarification
                or len(paths) != len(decision.paths) or any(
                not all(phrase in ' '.join(actual_path) for phrase in required)
                for actual_path, required in zip(decision.paths, paths))):
            error = 'incomplete_request'
    return dict(id=case['id'], family=case['family'], expected=expected, source=source,
                kind=decision.kind if decision else None, passed=error is None, error=error,
                fallback_calls=len(calls), result=asdict(actual) if source == 'local' else None)


def evaluate(module, artifact, split):
    data = load_questions()
    reference = module.ReferenceIndex(artifact['corpus'], artifact['chunks'])
    neutral = reference_context(artifact)
    rows = []
    for case in data[split]:
        evidence = neutral
        if case.get('evidence') == 'empty':
            evidence = ()
        elif case.get('evidence') == 'unknown':
            evidence = (replace(neutral[0], text='제품별 관찰 자료가 있습니다.'),)
        rows.append(assess(module, case, evidence, reference, data['required_paths']))
    return dict(split=split, size=len(rows), passed=sum(r['passed'] for r in rows),
                expected_local=sum(c['expected'] != 'fallback' for c in data[split]),
                errors=dict(Counter(r['error'] for r in rows if r['error'])),
                rows=rows, questions_sha256=QUESTIONS_SHA256,
                policy_sha256=hashlib.sha256(Path(module.__file__).read_bytes()).hexdigest(),
                scope='Routing and request structure only; fallback answer quality is not evaluated.',
                independent_review=False)


def load_policy(path):
    spec = importlib.util.spec_from_file_location('ml.rag_input_policy.evaluation_candidate', path)
    module = importlib.util.module_from_spec(spec)
    # dataclasses needs its module to be registered while building annotations.
    import sys
    sys.modules[spec.name] = module
    try:
        spec.loader.exec_module(module)
    finally:
        del sys.modules[spec.name]
    return module


def run(module, artifact, split):
    attempts = []
    def deny(*args, **kwargs):
        attempts.append(True)
        raise AssertionError('network_disabled_for_local_policy_evaluation')
    with patch.object(socket, 'getaddrinfo', deny), patch.object(socket.socket, 'connect', deny), \
            patch.object(httpx.Client, 'send', deny), patch.object(httpx.AsyncClient, 'send', deny):
        report = evaluate(module, artifact, split)
    if attempts:
        raise ValueError('evaluation_attempted_network')
    return dict(report, external_connection_attempts=0, new_api_calls=0, new_count_calls=0)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--split', choices=['development', 'confirmation'], required=True)
    parser.add_argument('--policy', type=Path, help='Optional immutable baseline module.')
    parser.add_argument('--output', required=True, type=Path)
    args = parser.parse_args()
    candidate = load_policy(args.policy) if args.policy else policy
    result = run(candidate, load_reference(), args.split)
    with args.output.open('x', encoding='utf-8', newline='\n') as stream:
        json.dump(result, stream, ensure_ascii=False, indent=2)
    print({k: v for k, v in result.items() if k != 'rows'})
