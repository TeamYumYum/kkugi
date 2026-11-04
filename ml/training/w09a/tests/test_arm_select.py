"""팔 선택과 개선 판정(플랜 2.5·2.6, D11). 수치는 규칙 `selection`·`judgement.improvement`에서 읽는다."""

from __future__ import annotations

import copy
import json

import pytest

from guard import rules as rules_mod
from guard.exit_codes import INPUT_REJECTED, GuardError
from training.w09a import arm_select


def _eval(det5: int, ex1: int, precision: str = "FP", n: int = 1000, stopped=None, gt5: int = 900, crop: str = "c" * 64,
          train: bool = True) -> dict:
    inputs = {"labels_csv": "l" * 64, "crop_source": crop, **({"train_result": "t" * 64} if train else {})}
    return {"precision": precision, "train_stopped": stopped, "inputs": inputs,
            "metrics": {"det_top5": {"correct": det5, "n": n}, "existing396_top1": {"correct": ex1, "n": n},
                        "gt_top5": {"correct": gt5, "n": n}}}


@pytest.fixture
def rules():
    return copy.deepcopy(rules_mod.load(rules_mod.DEFAULT_RULES))


def test_arm_selection(rules):
    """D11: 차이 3‰는 선택 지표로, 2‰ 이내는 기존396 Top1로 고른다. 멈춘 팔은 빼고, A0보다 낫지 않으면 후보 없음이다."""
    assert rules["selection"]["tie_permille"] == 2
    a0 = _eval(800, 700, train=False)
    by_metric = arm_select.choose(a0, [("A1-1:1", _eval(850, 700)), ("A1-3:1", _eval(853, 600))], rules)
    assert by_metric["chosen"] == "A1-3:1" and by_metric["tied"] == ["A1-3:1"]
    tied = arm_select.choose(a0, [("A1-1:1", _eval(850, 710)), ("A1-3:1", _eval(852, 700))], rules)
    assert tied["chosen"] == "A1-1:1" and sorted(tied["tied"]) == ["A1-1:1", "A1-3:1"]
    same = arm_select.choose(a0, [("first", _eval(850, 700)), ("second", _eval(850, 700))], rules)
    assert same["chosen"] == "first"
    stopped = arm_select.choose(a0, [("A2", _eval(900, 900, stopped={"reason": "arm_below_a0"})), ("A1", _eval(850, 700))], rules)
    assert stopped["chosen"] == "A1" and stopped["stopped"] == ["A2"]
    none = arm_select.choose(a0, [("A1", _eval(800, 900))], rules)
    assert none["chosen"] is None and none["best"] == "A1"
    assert arm_select.choose(a0, [("A2", _eval(900, 900, stopped={"reason": "x"}))], rules)["chosen"] is None
    with pytest.raises(GuardError) as e:  # 팔 비교는 FP끼리
        arm_select.choose(a0, [("A1", _eval(850, 700, precision="INT8"))], rules)
    assert e.value.code == INPUT_REJECTED


def test_improvement_uses_guard_judge(rules):
    """개선 판정은 guard.judge.improvement와 같다: 탐지 크롭 Top5 상승, 정답 크롭 Top5 하락 5‰ 이하. INT8끼리만."""
    base = _eval(800, 0, "INT8", gt5=900)
    assert arm_select.improvement(_eval(801, 0, "INT8", gt5=895), base, rules)["pass"] is True
    assert arm_select.improvement(_eval(801, 0, "INT8", gt5=894), base, rules)["pass"] is False
    assert arm_select.improvement(_eval(800, 0, "INT8", gt5=900), base, rules)["pass"] is False
    with pytest.raises(GuardError) as e:
        arm_select.improvement(_eval(801, 0, "FP"), base, rules)
    assert e.value.code == INPUT_REJECTED


def test_cli_arms(tmp_path):
    paths = {}
    for name, doc in (("a0", _eval(800, 700, train=False)), ("a1", _eval(850, 700))):
        paths[name] = tmp_path / f"{name}.json"
        paths[name].write_text(json.dumps(doc), encoding="utf-8")
    doc = arm_select.main(["arms", "--a0", str(paths["a0"]), "--arm", f"A1={paths['a1']}", "--out", str(tmp_path / "s.json"),
                           "--ledger", str(tmp_path / "l.jsonl"), "--run-id", "sel"])
    assert doc["selection"]["chosen"] == "A1" and doc["stage"] == "S4-select"
    with pytest.raises(GuardError) as e:
        arm_select.main(["arms", "--a0", str(paths["a0"]), "--arm", f"A1={paths['a1']}", "--arm", f"A1={paths['a1']}",
                         "--out", str(tmp_path / "t.json"), "--ledger", str(tmp_path / "l.jsonl"), "--run-id", "sel2"])
    assert e.value.code == INPUT_REJECTED


def test_inputs_must_match(rules):
    """리뷰 F5: 크롭 원천 SHA나 분모가 다른 평가끼리는 고르거나 판정하지 않는다. A0이 아닌 팔은 학습 결과가 이어져 있어야 한다."""
    a0 = _eval(800, 700, train=False)
    cases = [[("A1", _eval(850, 700, crop="d" * 64))], [("A1", _eval(850, 700, n=999))], [("A1", _eval(850, 700, train=False))]]
    for arms in cases:
        with pytest.raises(GuardError) as e:
            arm_select.choose(a0, arms, rules)
        assert e.value.code == INPUT_REJECTED
    base = _eval(800, 0, "INT8", train=False)
    for cand in (_eval(801, 0, "INT8", crop="d" * 64), _eval(801, 0, "INT8", n=999)):
        with pytest.raises(GuardError) as e:
            arm_select.improvement(cand, base, rules)
        assert e.value.code == INPUT_REJECTED
