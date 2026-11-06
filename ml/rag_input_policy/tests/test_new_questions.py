"""Fixed, API-free regression from newly authored questions."""
import json
from dataclasses import replace
from types import SimpleNamespace

import pytest

from ml.rag_input_policy import policy
from ml.rag_input_policy import evaluate_new_questions as evaluation


CASES = evaluation.load_questions()


@pytest.fixture(scope='module')
def artifact():
    return evaluation.load_reference()


@pytest.mark.parametrize('split', ['development', 'confirmation'])
def test_fixed_new_question_splits(artifact, split):
    result = evaluation.run(policy, artifact, split)
    assert result['size'] == {'development': 60, 'confirmation': 20}[split]
    assert result['passed'] == result['size'], [
        (r['id'], r['error']) for r in result['rows'] if not r['passed']
    ]
    assert result['external_connection_attempts'] == result['new_api_calls'] == result['new_count_calls'] == 0


def test_question_hash_protects_expectations(tmp_path):
    path = tmp_path/'altered.json'
    altered = json.loads(evaluation.QUESTIONS.read_bytes())
    altered['development'][0]['expected'] = 'fallback'
    path.write_text(json.dumps(altered), encoding='utf-8')
    with pytest.raises(ValueError, match='new_questions_changed'):
        evaluation.load_questions(path)


def test_partial_alternative_fails_even_with_correct_state(artifact):
    case = CASES['development'][0]
    evidence = evaluation.reference_context(artifact)
    reference = policy.ReferenceIndex(artifact['corpus'], artifact['chunks'])
    # The second path omits the serving amount. A nonempty clarification alone
    # must not pass the completeness check.
    incomplete = policy.MissingInputs('package_servings', '제공 횟수', (
        ('포장당 제공 횟수',), ('포장 총내용량',),
    ))
    candidate = SimpleNamespace(
        select=lambda *_args, **_kwargs: incomplete,
        answer_or_fallback=lambda *_args, **_kwargs: incomplete.answer(),
    )
    result = evaluation.assess(candidate, case, evidence, reference, CASES['required_paths'])
    assert result['error'] == 'incomplete_request'


def test_interception_of_complete_data_is_a_failure(artifact):
    case = CASES['development'][5]
    evidence = evaluation.reference_context(artifact)
    reference = policy.ReferenceIndex(artifact['corpus'], artifact['chunks'])
    wrong = policy.MissingInputs('package_servings', '제공 횟수', (('불필요한 자료',),))
    candidate = SimpleNamespace(
        select=lambda *_args, **_kwargs: wrong,
        answer_or_fallback=lambda *_args, **_kwargs: wrong.answer(),
    )
    assert evaluation.assess(candidate, case, evidence, reference, CASES['required_paths'])['error'] == 'incorrect_intercept'


def test_omitted_material_in_rendered_answer_is_a_failure(artifact):
    case = CASES['development'][0]
    evidence = evaluation.reference_context(artifact)
    reference = policy.ReferenceIndex(artifact['corpus'], artifact['chunks'])
    decision = policy.select(case['question'], evidence, reference)
    candidate = SimpleNamespace(
        select=lambda *_args, **_kwargs: decision,
        answer_or_fallback=lambda *_args, **_kwargs: replace(decision.answer(), clarification='자료를 보내 주세요.'),
    )
    assert evaluation.assess(candidate, case, evidence, reference, CASES['required_paths'])['error'] == 'incomplete_request'


@pytest.mark.parametrize('question', ['칼슘 1.5mg은 몇 %DV인가요?', '나트륨 12.25mg은 얼마인가요?'])
def test_decimal_does_not_count_as_an_extra_sentence(question):
    assert policy.single_request(question)


def test_network_attempt_fails_evaluation(artifact, monkeypatch):
    import socket
    native_select = policy.select
    def selects_with_network(*args, **kwargs):
        try:
            socket.getaddrinfo('blocked.invalid', 443)
        except AssertionError:
            pass
        return native_select(*args, **kwargs)
    monkeypatch.setattr(policy, 'select', selects_with_network)
    with pytest.raises(ValueError, match='evaluation_attempted_network'):
        evaluation.run(policy, artifact, 'development')
