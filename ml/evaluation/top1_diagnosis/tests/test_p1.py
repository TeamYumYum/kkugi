from __future__ import annotations

import sys

import pytest

from evaluation.top1_diagnosis import p1
from evaluation.top1_diagnosis.tests.conftest import CLUSTERS, bundle, food, rules, spread
from guard.exit_codes import INPUT_REJECTED, GuardError


def test_recompute_without_model_run(monkeypatch):
    """T19(427): 저장 벡터만으로 기존79 S1을 다시 센다. onnxruntime을 막아도 돈다. 마스크 전 값은 411 D1과 같다."""
    monkeypatch.setitem(sys.modules, "onnxruntime", None)
    result = p1.diagnose(bundle(spread(n_ok_b8=10, n_ok_v3=14, total=27, masked_extra=3)), rules())
    assert result["model_runs"] == 0
    assert result["full"]["b8"] == {"correct": 10, "total": 27, "precision": "INT8"}
    assert result["full"]["b8_masked"]["correct"] == 13
    assert result["full"]["v3"] == {"correct": 14, "total": 27, "precision": "FP32"}
    assert all(r["b8_ok"] == (r["b8_top1"] == r["name"]) for r in result["foods"])


def test_mask_restricts_to_existing396():
    """D1: B8 Top1이 신규 코드이고 396 안 최고점이 정답이면 마스크 뒤에만 정답이다. 신규 이름 음식은 세지 않는다."""
    foods = spread(9, 9, 18)
    foods[0] = food("p000-t01", CLUSTERS[0], "E0", b8=["N1", "N0", "E0"], v3=["E0"])
    foods.append(food("p100-t01", CLUSTERS[0], "N0", b8=["N0"], v3=["E0"]))
    result = p1.diagnose(bundle(foods), rules())
    row = next(r for r in result["foods"] if r["id"] == "p000-t01")
    assert row["b8_top1"] == "N1" and row["b8_masked_top1"] == "E0" and row["b8_masked_ok"] and not row["b8_ok"]
    assert result["gained_by_mask"] == ["p000-t01"]
    assert result["full"]["b8"]["total"] == 18


def test_unmatched_and_not_run_are_wrong():
    """D2: 탐지 미대응과 미실행 음식은 분모에 남고 세 값 모두 오답이다."""
    foods = spread(9, 9, 18)
    foods[0] = food("p000-t01", CLUSTERS[0], "E0", matched=False)
    foods[1] = food("p001-t01", CLUSTERS[1], "E1", not_run=True)
    result = p1.diagnose(bundle(foods), rules())
    assert result["full"]["b8"] == {"correct": 7, "total": 18, "precision": "INT8"}
    for fid in ("p000-t01", "p001-t01"):
        row = next(r for r in result["foods"] if r["id"] == fid)
        assert row["roi"] is None and not (row["b8_ok"] or row["b8_masked_ok"] or row["v3_ok"])


def test_mismatch_with_411_rejected():
    """D3: 벡터로 다시 센 Top1이 411 D1과 한 음식이라도 다르면 코드 2다."""
    b = bundle(spread(9, 9, 18))
    b["foods"][3]["d1_411"]["B8"] = not b["foods"][3]["d1_411"]["B8"]
    with pytest.raises(GuardError) as e:
        p1.diagnose(b, rules())
    assert e.value.code == INPUT_REJECTED


def test_loco_unstable():
    """D4: 전체는 회복인데 군집 하나를 빼면 미회복이면 불안정이다. 하위 자료 수가 규칙 군집 수와 다르면 코드 2다."""
    # 40음식: B8 마스크 18, v3 20 → −5.0%p로 회복. C0(5음식)이 B8만 모두 맞히므로 C0를 빼면 13/35 vs 20/35.
    foods = []
    for i in range(40):
        cluster = CLUSTERS[0] if i < 5 else CLUSTERS[1 + i % 8]
        name = "E0"
        b8_ok = i < 5 or 5 <= i < 18
        v3_ok = not (i < 5) and i < 25
        foods.append(food(f"p{i:03d}-t01", cluster, name, ["E0"] if b8_ok else ["E1"], ["E0"] if v3_ok else ["E1"]))
    result = p1.diagnose(bundle(foods), rules())
    assert (result["full"]["b8_masked"]["correct"], result["full"]["v3"]["correct"]) == (18, 20)
    assert result["recovered"] is True and result["unstable"] is True
    c0 = next(s for s in result["subsets"] if s["dropped_cluster"] == CLUSTERS[0])
    assert c0["recovered"] is False and (c0["b8_masked"]["correct"], c0["v3"]["correct"]) == (13, 20)

    eight = [f for f in spread(9, 9, 18) if f["cluster"] != CLUSTERS[8]]
    with pytest.raises(GuardError) as e:
        p1.diagnose(bundle(eight), rules())
    assert e.value.code == INPUT_REJECTED


def test_threshold_from_rules():
    """D5: 회복 기준은 규칙 값이다. −5.0%p(2/40)는 회복, 실제 분모 79에서 −5.06%p(4/79)와 −7.5%p는 미회복이다.
    규칙을 −80으로 바꾸면 둘 다 회복이다."""
    at_limit = bundle(spread(n_ok_b8=18, n_ok_v3=20, total=40))
    just_beyond = bundle(spread(n_ok_b8=33, n_ok_v3=37, total=79))
    beyond = bundle(spread(n_ok_b8=17, n_ok_v3=20, total=40))
    assert p1.diagnose(at_limit, rules())["recovered"] is True
    assert p1.diagnose(just_beyond, rules())["recovered"] is False
    assert p1.diagnose(beyond, rules())["recovered"] is False
    loose = rules()
    loose["diagnosis"]["p1_recovery_permille"] = -80
    assert p1.diagnose(just_beyond, loose)["recovered"] is True
    assert p1.diagnose(beyond, loose)["recovered"] is True
