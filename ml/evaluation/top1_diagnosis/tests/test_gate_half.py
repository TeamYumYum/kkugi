"""게이트 절반 기존396 회귀 게이트(S15P31E101-627 플랜 3장 T1~T5, 427 T15·T28·T30). 모든 자료는 합성이다."""

from __future__ import annotations

import json
import os
from pathlib import Path

import pytest

from evaluation.top1_diagnosis import gate_half, v2eval
from evaluation.top1_diagnosis.tests.conftest import V3_CODES, rules, write_json
from evaluation.top1_diagnosis.tests.test_v2 import Fake, _v2
from guard.exit_codes import G3_INVALID, INPUT_PIN_MISMATCH, INPUT_REJECTED, LEDGER_INTEGRITY, GuardError
from guard.ledger import Ledger

CAND_CODES = [*V3_CODES, "N0"]
PROD_CODES = ["E0", "E1", "E2", "E3", "P0"]


def _fakes(cand: dict, v3: dict, prod: dict) -> dict[str, Fake]:
    """회색 값 → 정답 코드. 사전에 없는 값은 각 모델의 마지막 코드로 답한다(오답)."""
    return {"candidate": Fake("candidate", "INT8", CAND_CODES, cand), "v3": Fake("v3", "FP32", V3_CODES, v3),
            "production": Fake("production", "FP32", PROD_CODES, prod)}


def _gate(tmp_path, codes: list[str]):
    return _v2(tmp_path, {"diagnosis": ["E0", "E1"], "gate": codes, "val": ["E3"]})


def _right(codes: list[str], start: int, wrong: set[int] = frozenset()) -> dict:
    """게이트 행 회색 값 start.. 에 대한 답 사전. `wrong`의 순번은 v3 코드 중 다음 코드로 답해 오답이 된다."""
    other = {c: V3_CODES[(V3_CODES.index(c) + 1) % len(V3_CODES)] for c in V3_CODES}
    return {start + i: other[c] if i in wrong else c for i, c in enumerate(codes)}


def test_gate_part_opens_only_gate_half(tmp_path):
    """T1: 게이트 평가 행은 게이트 절반뿐이다. 진단 절반과 val 사진은 막힌 경로이고, 열려 하면 코드 2다."""
    freeze, sha, manifest, root = _gate(tmp_path, ["E0", "E1", "E2"])
    data = v2eval.load(freeze, sha, manifest, root, "gate")
    assert [r["stem"] for r in data["rows"]] == ["gate003", "gate004", "gate005"]
    assert data["blocked"] == {"work1024/E0/diagnosis001.png", "work1024/E1/diagnosis002.png", "work1024/E3/val006.png"}
    fakes = _fakes(*[_right(["E0", "E1", "E2"], 3)] * 3)
    m = gate_half.measure(data, {n: f.model for n, f in fakes.items()})
    assert all(sorted(f.seen) == [3, 4, 5] for f in fakes.values())
    assert m["opened_images"] == 9 and m["blocked_opened"] == 0 and m["existing396_images"] == 3
    with pytest.raises(GuardError) as e:
        v2eval.Opener(root, data["blocked"])("work1024/E0/diagnosis001.png")
    assert e.value.code == INPUT_REJECTED


def _measure(tmp_path, codes, cand_wrong=(), v3_wrong=(), prod_wrong=()):
    freeze, sha, manifest, root = _gate(tmp_path, codes)
    data = v2eval.load(freeze, sha, manifest, root, "gate")
    fakes = _fakes(_right(codes, 3, set(cand_wrong)), _right(codes, 3, set(v3_wrong)), _right(codes, 3, set(prod_wrong)))
    return gate_half.measure(data, {n: f.model for n, f in fakes.items()})


def test_regression_fails_below_v3(tmp_path):
    """T2(427 T15): 후보가 v3보다 한 장 적게 맞히면 Production보다 높아도 실패다."""
    codes = ["E0", "E1", "E2", "E3"] * 5
    m = _measure(tmp_path, codes, cand_wrong={0, 1}, v3_wrong={2}, prod_wrong={3, 4, 5})
    result = gate_half.verdict(m, rules())
    assert m["rates"]["candidate"]["correct"] == 18 and m["rates"]["v3"]["correct"] == 19
    assert result["pass"] is False and result["ge_v3"] is False and result["ge_production"] is True


def test_regression_fails_below_production_with_drops(tmp_path):
    """T3(427 T30): v3 이상이지만 Production 미달이고, Production 대비 5%p 넘게 떨어진 두 클래스를 낸다."""
    codes = ["E0", "E1", "E2", "E3"] * 5  # 클래스마다 5장. 순번 0·4·8·12·16이 E0, 1·5·…가 E1이다
    m = _measure(tmp_path, codes, cand_wrong={0, 1}, v3_wrong={2, 3, 6})
    result = gate_half.verdict(m, rules())
    assert (m["rates"]["candidate"]["correct"], m["rates"]["v3"]["correct"], m["rates"]["production"]["correct"]) == (18, 17, 20)
    assert result["pass"] is False and result["ge_v3"] is True and result["ge_production"] is False
    assert result["class_drops"]["production"] == ["E0", "E1"]
    assert result["class_drop_detail"]["production"][0] == {"code": "E0", "n": 5, "production": 5, "candidate": 4}
    masked = m["rates"]["candidate_masked396"]
    assert masked["precision"] == "INT8" and masked["total"] == 20


def _cli(tmp_path, monkeypatch, fakes, s8_files=None, s8_over=None, requant_int8=None, s8_row=True, patch_ledger=True):
    """합성 게이트 실행 인자. 후보 폴더 `requant.json`, S8 출력, 원장의 `S8-check` 행을 만든다.
    `patch_ledger`면 규칙의 접근 원장 경로를 이 테스트 원장으로 바꾼다(실제 규칙은 서버 경로다)."""
    codes = ["E0", "E1", "E2", "E3"]
    freeze, sha, manifest, root = _gate(tmp_path, codes)
    pins = {n: {f: f"{n}-{f}".ljust(64, "0")[:64] for f in v2eval.MODEL_FILES} for n in ("candidate", "v3", "production")}
    write_json(tmp_path / "pins.json", pins)
    requant_sha = write_json(tmp_path / "cand" / "requant.json", {"int8": requant_int8 or pins["candidate"]})
    files = s8_files or {f"int8/{f}": s for f, s in pins["candidate"].items()}
    s8 = {"stage": "S8-check", "gap": {"over_limit": False}, "files": {**files, "int8/requant.json": requant_sha},
          **(s8_over or {})}
    s8_sha = write_json(tmp_path / "s8.json", s8)
    ledger = tmp_path / "ledger.jsonl"
    if s8_row:
        Ledger(ledger).append({"run_id": "s8-check", "stage": "S8-check", "output_sha": s8_sha, "exit_code": 0})
    if patch_ledger:
        monkeypatch.setattr(gate_half, "access_ledger_path", lambda rules: Path(os.path.realpath(ledger)))
    monkeypatch.setattr(gate_half.v2eval, "load_model", lambda name, precision, folder, p, threads=None: fakes[name].model)
    return ["--freeze", str(freeze), "--freeze-sha", sha, "--manifest", str(manifest), "--dataset", str(root),
            "--candidate", str(tmp_path / "cand"), "--s8", str(tmp_path / "s8.json"), "--s8-sha", s8_sha,
            "--v3", str(tmp_path / "v3"), "--production", str(tmp_path / "prod"), "--pins", str(tmp_path / "pins.json"),
            "--ledger", str(ledger), "--run-id", "gate-test", "--workers", "1"]


def test_cli_pass_and_ledger_once(tmp_path, monkeypatch):
    """T4(427 T28): 통과하면 결과, 원장 접근·결과 행, 표지 파일을 쓴다. 두 번째 실행은 사진을 열기 전에 코드 6이다.
    표지 뒤 원장을 자르면 코드 10이다(리뷰 F1)."""
    right = _right(["E0", "E1", "E2", "E3"], 3)
    fakes = _fakes(right, right, right)
    argv = _cli(tmp_path, monkeypatch, fakes)
    gate_half.main([*argv, "--out", str(tmp_path / "g1.json")])
    doc = json.loads((tmp_path / "g1.json").read_text(encoding="utf-8"))
    assert doc["regression"]["pass"] is True and doc["jira"] == "S15P31E101-627" and doc["stage"] == "G2-gate"
    ledger = tmp_path / "ledger.jsonl"
    rows = Ledger(ledger).rows()
    assert [r["stage"] for r in rows] == ["S8-check", "G2-gate-access", "G2-gate"]
    assert rows[1]["inputs"]["s8"] == doc["inputs"]["s8"] and rows[2]["output_path"] == str(tmp_path / "g1.json")
    anchor = json.loads((tmp_path / "ledger.jsonl.gate-anchor.json").read_text(encoding="utf-8"))
    assert anchor["ledger_rows"] == 2 and anchor["run_id"] == "gate-test"
    seen = [list(f.seen) for f in fakes.values()]
    with pytest.raises(GuardError) as e:
        gate_half.main([*argv, "--out", str(tmp_path / "g2.json")])
    assert e.value.code == G3_INVALID and not (tmp_path / "g2.json").exists()
    assert [list(f.seen) for f in fakes.values()] == seen  # 두 번째 실행은 사진을 열지 않았다
    assert len(Ledger(ledger).rows()) == 3
    ledger.write_bytes(ledger.read_bytes().split(b"\n")[0] + b"\n")  # 접근 행을 잘라 낸다
    with pytest.raises(GuardError) as e:
        gate_half.main([*argv, "--out", str(tmp_path / "g3.json")])
    assert e.value.code == LEDGER_INTEGRITY


def test_rejects_bad_inputs(tmp_path, monkeypatch):
    """T5: 후보 코드에 v3 코드가 빠짐·S8 미통과·원장에 S8-check 행 없음·CPU 스레드 합 48 초과는 코드 2,
    후보 핀이 S8 묶음이나 requant.json과 다르면 코드 4, 접근 원장이 규칙 경로가 아니면 코드 6. 모두 접근 행이 없다."""
    right = _right(["E0", "E1", "E2", "E3"], 3)
    short = _fakes(right, right, right)
    short["candidate"] = Fake("candidate", "INT8", ["E0", "E1", "E2", "N0"], right)
    other = {f: "1" * 64 for f in v2eval.MODEL_FILES}
    cases = [(INPUT_REJECTED, {"fakes": short}),
             (INPUT_REJECTED, {"s8_over": {"gap": {"over_limit": True}}}),
             (INPUT_REJECTED, {"s8_row": False}),
             (INPUT_PIN_MISMATCH, {"s8_files": {"int8/model.onnx": "0" * 64}}),
             (INPUT_PIN_MISMATCH, {"requant_int8": other}),
             (G3_INVALID, {"patch_ledger": False})]
    for i, (code, kw) in enumerate(cases):
        case = tmp_path / f"c{i}"
        argv = _cli(case, monkeypatch, kw.pop("fakes", _fakes(right, right, right)), **kw)
        with pytest.raises(GuardError) as e:
            gate_half.main([*argv, "--out", str(case / "g.json")])
        assert e.value.code == code and not (case / "g.json").exists(), (i, e.value)
        rows = Ledger(case / "ledger.jsonl").rows()
        assert all(r["stage"] == "S8-check" for r in rows) and not (case / "ledger.jsonl.gate-anchor.json").exists()
    argv = _cli(tmp_path / "threads", monkeypatch, _fakes(right, right, right))  # CPU 스레드 합 48 초과
    with pytest.raises(GuardError) as e:
        gate_half.main([*argv, "--workers", "8", "--ort-threads", "41", "--out", str(tmp_path / "threads" / "g.json")])
    assert e.value.code == INPUT_REJECTED and len(Ledger(tmp_path / "threads" / "ledger.jsonl").rows()) == 1


def test_limited_threads_model_matches_classifier(tmp_path):
    """스레드를 막은 모델(`load_model(threads=2)`)은 `Classifier`와 같은 코드 순서·전처리·로짓을 낸다."""
    pytest.importorskip("onnxruntime")
    pytest.importorskip("torch")
    import numpy as np
    from PIL import Image

    from training.w09a.tests.conftest import tiny_model_dir

    pins = tiny_model_dir(tmp_path / "m")
    a = v2eval.load_model("v3", "FP32", tmp_path / "m", pins)
    b = v2eval.load_model("v3", "FP32", tmp_path / "m", pins, threads=2)
    im = Image.new("RGB", (40, 30), (200, 40, 90))
    x = a.preprocess(im, (2, 2, 30, 20))
    assert a.codes == b.codes and np.array_equal(x, b.preprocess(im, (2, 2, 30, 20)))
    assert np.allclose(a.logits(x), b.logits(x))
