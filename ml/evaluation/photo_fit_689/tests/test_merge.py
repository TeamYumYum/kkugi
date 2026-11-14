"""photo_fit_689.merge: 나눈 결과를 더하면 한 번에 잰 결과와 같고, 어긋난 부분 결과는 거부하는지 본다(플랜 T3~T6)."""

from __future__ import annotations

import numpy as np
import pytest

pytest.importorskip("onnxruntime")

from evaluation.photo_fit_689 import compare, merge
from guard.exit_codes import GuardError

BATCH = 32
TOTAL = 96


def _logits(seed: int, n: int = TOTAL, classes: int = 8) -> dict[str, dict[str, np.ndarray]]:
    rng = np.random.default_rng(seed)
    return {cond: {m: rng.normal(size=(n, classes)).astype(np.float32) for m in compare.MODES} for cond in compare.CONDITIONS}


def _metrics(logits, truth, lo: int = 0, hi: int = TOTAL) -> dict:
    return {cond: compare.metrics({m: lg[lo:hi] for m, lg in by_mode.items()}, truth[lo:hi]) for cond, by_mode in logits.items()}


def _part(metrics: dict, offset: int, **over) -> dict:
    doc = {"inputs": {"model": "a"}, "batch_size": BATCH, "code_commit": "abc", "rules_sha256": "r", "val_rows_total": TOTAL,
           "offset": offset, "stopped": None, "code_dirty": False, "seconds": 1.5, "metrics": metrics}
    return doc | over


def _halves(seed: int = 0) -> tuple[dict, dict, dict]:
    logits = _logits(seed)
    truth = np.random.default_rng(seed + 100).integers(0, 8, TOTAL).tolist()
    whole = _metrics(logits, truth)
    return whole, _part(_metrics(logits, truth, 0, 64), 0), _part(_metrics(logits, truth, 64, TOTAL), 64)


def _fake(top1: dict[str, int], top3: dict[str, int], whole_top1: dict[str, int] | None = None) -> dict:
    """모드별 Top1·Top3 맞힌 수가 주어진 지표(두 조건 같은 값, 전체 사진 Top1만 따로 지정 가능)."""
    def cond(t1):
        return {m: {"top1": t1[m], "top3": top3[m], "top5": 90, "n": TOTAL} for m in compare.MODES}
    return {"whole": cond(whole_top1 or top1), "gt": cond(top1)}


def test_merged_halves_equal_whole():
    """T3: 배치 경계에서 나눈 두 지표를 합치면 전체 지표와 같다(두 조건, only_c·only_this 포함)."""
    whole, a, b = _halves()
    got = merge.merge([b, a], None)
    assert got["metrics"] == whole
    assert got["parts"] == [{"offset": 0, "n": 64, "seconds": 1.5}, {"offset": 64, "n": 32, "seconds": 1.5}]
    assert got["val_rows_total"] == TOTAL


def test_merge_rejects_bad_coverage():
    """T4: 빈틈, 겹침, 짧은 끝, 0이 아닌 시작은 거부한다."""
    _, a, b = _halves()
    cases = {"gap": [a, b | {"offset": 96}], "overlap": [a, b | {"offset": 32}], "no_start": [b],
             "short_end": [a]}
    for parts in cases.values():
        with pytest.raises(GuardError):
            merge.merge(parts, None)


def test_merge_rejects_mismatched_runs():
    """T5: 입력 핀·배치 크기·코드 커밋·규칙 SHA 중 하나가 다르거나, 중단됐거나, 커밋되지 않은 코드로 잰 부분 결과는 거부한다."""
    _, a, b = _halves()
    for key, value in (("inputs", {"model": "z"}), ("batch_size", 16), ("code_commit", "zzz"), ("rules_sha256", "q"),
                       ("val_rows_total", TOTAL + 1), ("stopped", "시간 초과"), ("code_dirty", True), ("code_dirty", None)):
        with pytest.raises(GuardError):
            merge.merge([a, b | {key: value}], None)


def test_reproduced_and_adopt():
    """T6: 재현 여부와 채택 판정이 규칙대로 나온다. 재현 실패면 adopt는 null이다."""
    c = {"C": 50, "P": 50, "S": 50}
    base3 = {"C": 80, "P": 80, "S": 80}

    def run(top1, top3, whole_top1=None, expect=(50, 90)):
        m = _fake(top1, top3, whole_top1)
        return merge.merge([_part(m, 0)], expect)

    assert run(c, base3)["reproduced"] is True
    assert run({"C": 50, "P": 60, "S": 49}, base3)["adopt"] == "P"
    assert run({"C": 50, "P": 60, "S": 60}, base3, {"C": 50, "P": 60, "S": 70})["adopt"] == "S"
    assert run({"C": 50, "P": 60, "S": 60}, base3, {"C": 50, "P": 60, "S": 60})["adopt"] == "P"
    assert run({"C": 50, "P": 60, "S": 60}, base3, {"C": 50, "P": 70, "S": 60})["adopt"] == "P"
    assert run({"C": 50, "P": 49, "S": 51}, {"C": 80, "P": 80, "S": 79})["adopt"] == "none"
    assert merge.merge([_part(_fake(c, base3), 0)], None)["reproduced"] is None
    assert merge.merge([_part(_fake(c, base3), 0)], None)["adopt"] is None
    bad = run({"C": 50, "P": 60, "S": 60}, base3, expect=(51, 90))
    assert bad["reproduced"] is False and bad["adopt"] is None
