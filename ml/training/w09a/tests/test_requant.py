"""S8 재양자화(플랜 2.7, 427 T14, 434 리뷰 F6)."""

from __future__ import annotations

import json

import pytest

pytest.importorskip("onnxruntime")
pytest.importorskip("torch")

from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError  # noqa: E402
from guard.ledger import Ledger  # noqa: E402
from training.w09a import common, requant  # noqa: E402
from training.w09a.tests.conftest import sha, tiny_model_dir  # noqa: E402


def _common(tmp, run_id):
    return ["--ledger", str(tmp / "ledger.jsonl"), "--run-id", run_id]


def _quantized(tmp):
    """작은 FP 모델과 그 int8 폴더, `requant quantize` 결과를 만든다."""
    pins = tiny_model_dir(tmp / "fp")
    doc = requant.main(["quantize", "--fp-dir", str(tmp / "fp"), *[x for f, s in pins.items() for x in ("--pin", f"{f}={s}")],
                        "--out-dir", str(tmp / "int8"), *_common(tmp, "q")])
    return pins, doc


def _eval(path, precision, correct, model_sha, n=1000, crop="c" * 64):
    path.write_text(json.dumps({"precision": precision,
                                "inputs": {"labels_csv": "l" * 64, "crop_source": crop, "model": {"model.onnx": model_sha}},
                                "metrics": {"gt_top1": {"correct": correct, "n": n}}}), encoding="utf-8")
    return path


def test_quantize_records_agreement(tmp_path, monkeypatch):
    """FP 폴더를 MatMul 동적 int8로 바꾸고, 같은 난수 입력의 Top1 일치 수와 최대 오차를 남긴다. 두 모델 파일을 실제로 쓴다."""
    used = []
    real = requant.onnx_logits
    monkeypatch.setattr(requant, "onnx_logits", lambda path, threads: used.append((path, threads)) or real(path, threads))
    pins, doc = _quantized(tmp_path)
    ag = doc["agreement"]
    # 두 파일을 실제로 쓰고, 세션 스레드는 늘 명시한 상한이다(434 CPU 재발 방지)
    assert used == [(tmp_path / "fp" / "model.onnx", 8), (tmp_path / "int8" / "model.onnx", 8)]
    assert ag["inputs"] == requant.AGREEMENT_INPUTS and ag["input_kind"] == "standard_normal"
    assert 0 <= ag["top1_agree"] <= ag["inputs"] and ag["max_abs_logit_diff"] > 0  # int8이라 FP와 bit 동일하지 않다
    assert doc["int8"]["model.onnx"] == sha(tmp_path / "int8" / "model.onnx") != pins["model.onnx"]
    assert (tmp_path / "int8" / "classes.json").read_bytes() == (tmp_path / "fp" / "classes.json").read_bytes()
    row = [r for r in Ledger(tmp_path / "ledger.jsonl").rows() if r["stage"] == "S8-quantize"][-1]
    assert row["output_sha"] == sha(tmp_path / "int8" / "requant.json")
    with pytest.raises(GuardError) as e:
        requant.main(["quantize", "--fp-dir", str(tmp_path / "fp"), "--pin", f"model.onnx={pins['model.onnx']}",
                      "--out-dir", str(tmp_path / "x"), *_common(tmp_path, "q2")])
    assert e.value.code == INPUT_REJECTED


def test_int8_fp_gap(tmp_path):
    """427 T14·리뷰 F6: v2 val 정답 크롭 Top1의 FP·INT8 차이는 양방향으로 5‰까지 통과하고, 6‰면 종료 코드 1로 멈춘다.
    평가한 두 모델과 묶음 파일이 `requant quantize` 기록과 다르면 코드 4다."""
    pins, rq = _quantized(tmp_path)
    fp_sha, q_sha = pins["model.onnx"], rq["int8"]["model.onnx"]
    rq_path = tmp_path / "int8" / "requant.json"
    files = ["--file", f"fp/model.onnx={tmp_path / 'fp' / 'model.onnx'}", "--file", f"int8/model.onnx={tmp_path / 'int8' / 'model.onnx'}"]
    fp = _eval(tmp_path / "fp.json", "FP", 900, fp_sha)

    def check(int8_path, out, extra=files, fp_path=fp):
        return ["check", "--fp-eval", str(fp_path), "--int8-eval", str(int8_path), "--requant", str(rq_path), *extra,
                "--out", str(tmp_path / out), *_common(tmp_path, out)]

    for correct in (895, 905):  # INT8이 5‰ 낮거나 높다
        doc = requant.main(check(_eval(tmp_path / f"q{correct}.json", "INT8", correct, q_sha), f"ok{correct}.json"))
        assert doc["gap"]["over_limit"] is False and doc["gap"]["direction"] == "both"
        assert doc["files"]["int8/model.onnx"] == q_sha and doc["inputs"]["requant"] == sha(rq_path)
    for correct in (894, 906):
        argv = check(_eval(tmp_path / f"q{correct}.json", "INT8", correct, q_sha), f"bad{correct}.json")
        assert common.cli(lambda a=argv: requant.main(a)) == common.STOPPED
        assert json.loads((tmp_path / f"bad{correct}.json").read_text(encoding="utf-8"))["gap"]["over_limit"] is True
    row = [r for r in Ledger(tmp_path / "ledger.jsonl").rows() if r["stage"] == "S8-check"][-1]
    assert row["exit_code"] == common.STOPPED

    ok = _eval(tmp_path / "q900.json", "INT8", 900, q_sha)
    links = (("wrong-int8-eval", check(_eval(tmp_path / "w1.json", "INT8", 900, "9" * 64), "l1.json")),
             ("wrong-fp-eval", check(ok, "l2.json", fp_path=_eval(tmp_path / "w2.json", "FP", 900, "8" * 64))),
             ("bundle-swapped", check(ok, "l3.json", extra=["--file", f"fp/model.onnx={tmp_path / 'int8' / 'model.onnx'}",
                                                              "--file", f"int8/model.onnx={tmp_path / 'int8' / 'model.onnx'}"])),
             ("bundle-missing", check(ok, "l4.json", extra=[])))
    for name, argv in links:
        with pytest.raises(GuardError) as e:
            requant.main(argv)
        assert e.value.code == INPUT_PIN_MISMATCH, name

    for name, a, b in (("prec", _eval(tmp_path / "p1.json", "INT8", 900, fp_sha), ok),
                       ("crop", fp, _eval(tmp_path / "p2.json", "INT8", 899, q_sha, crop="d" * 64)),
                       ("n", fp, _eval(tmp_path / "p3.json", "INT8", 899, q_sha, n=999))):
        with pytest.raises(GuardError) as e:
            requant.main(check(b, f"{name}.out.json", fp_path=a))
        assert e.value.code == INPUT_REJECTED, name
