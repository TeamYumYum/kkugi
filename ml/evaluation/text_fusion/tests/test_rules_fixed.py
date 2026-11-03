from __future__ import annotations

import copy
import json
import shutil

import pytest

from evaluation.text_fusion import fusion
from evaluation.text_fusion.tests.test_fusion import _cli_inputs
from guard import rules as rules_mod
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, RULES_SHA_MISMATCH, GuardError

RULES = rules_mod.load(rules_mod.DEFAULT_RULES)


def _code(fn) -> int:
    with pytest.raises(GuardError) as e:
        fn()
    return e.value.code


def test_t35(tmp_path):
    """T8(427 T35): 빈 슬롯·모르는 규칙은 코드 2, 커밋본과 다른 규칙 파일은 코드 3, 규칙 값 인자는 파싱 거부,
    사전 SHA가 다르면 코드 4다. 모두 출력이 없다."""
    assert _code(lambda: fusion.rule_of({**RULES, "w10": None})) == INPUT_REJECTED
    for key, value in (("keep_classifier_top", 3), ("rule", "rrf"), ("score_mixing", True), ("output_top", 6)):
        changed = copy.deepcopy(RULES)
        changed["w10"][key] = value
        assert _code(lambda: fusion.rule_of(changed)) == INPUT_REJECTED

    # 임시 저장소에 규칙을 커밋한 상태다. 사전 SHA가 다르면 규칙 대조를 통과한 뒤 코드 4가 난다.
    argv = _cli_inputs(tmp_path)
    out = tmp_path / "res" / "fused.json"
    tampered = tmp_path / "dict" / "text-dictionary-v2.json"
    tampered.parent.mkdir()
    shutil.copy(fusion.dictionary_mod.DEFAULT_DICTIONARY, tampered)
    tampered.write_bytes(tampered.read_bytes() + b"\n")
    assert _code(lambda: fusion.main(argv + ["--dictionary", str(tampered)])) == INPUT_PIN_MISMATCH
    assert not out.exists()

    with pytest.raises(SystemExit) as e:
        fusion.main(argv + ["--keep-classifier-top", "3"])
    assert e.value.code == 2

    # 커밋본은 그대로 두고 작업 파일의 깊이만 바꾼다. 커밋 blob과 SHA가 달라 코드 3이다(리뷰 F5).
    rules_path = tmp_path / "repo" / "ml" / "guard" / "g2-rules.json"
    edited = json.loads(rules_path.read_text(encoding="utf-8"))
    edited["w10"]["keep_classifier_top"] = 3
    rules_path.write_bytes((json.dumps(edited, ensure_ascii=False, indent=2) + "\n").encode("utf-8"))
    with pytest.raises(GuardError) as e:
        fusion.main(argv)
    assert e.value.code == RULES_SHA_MISMATCH and "기대값" in str(e.value)
    assert not out.exists()


def test_w10_version_diff(tmp_path):
    """T9: 현재 규칙과 `supersedes`가 가리키는 커밋된 이전 버전은 version·supersedes·w10만 다르다."""
    history = rules_mod.committed_history(rules_mod.DEFAULT_RULES)
    previous = next((c, doc) for c, sha, doc in history if sha == RULES["supersedes"])
    commit, prev_doc = previous
    assert {k for k in RULES if RULES[k] != prev_doc[k]} == {"version", "supersedes", "w10"}
    assert prev_doc["w10"] is None and RULES["w10"]["dictionary"]["sha256"] == rules_mod.sha256_file(fusion.dictionary_mod.DEFAULT_DICTIONARY)

    prev_path = tmp_path / "prev.json"
    prev_path.write_bytes(rules_mod._git(rules_mod.DEFAULT_RULES.parent, "show", f"{commit}:ml/guard/g2-rules.json"))
    rules_mod.verify_chain(RULES, prev_path)
