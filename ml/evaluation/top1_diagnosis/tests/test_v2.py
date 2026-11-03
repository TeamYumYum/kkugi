from __future__ import annotations

import csv
import json

import numpy as np
import pytest
from PIL import Image

from evaluation.top1_diagnosis import p1, p3, p4, v2eval
from evaluation.top1_diagnosis.tests.conftest import B8_CODES, V3_CODES, bundle, rules, spread, write_json
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError

FIELDS = ["stem", "set_id", "code", "split", "raw_path", "work_path", "raw_w", "raw_h", "work_w", "work_h", "dish_xmin",
          "dish_ymin", "dish_xmax", "dish_ymax", "food_xmin", "food_ymin", "food_xmax", "food_ymax", "multi_food", "source"]


def _v2(tmp_path, parts: dict[str, list[str]], train: list[str] = ()):
    """`parts`는 분할 부분별 정답 코드 목록이다. 사진 한 장이 묶음 하나이고, 사진마다 회색 값이 다르다."""
    root = tmp_path / "ds"
    bundles, labels, value = [], [], 0
    for part, codes in parts.items():
        split, half = {"diagnosis": ("test", "diagnosis"), "gate": ("test", "gate"), "val": ("val", None)}[part]
        for code in codes:
            value += 1
            stem = f"{part}{value:03d}"
            work = f"work1024/{code}/{stem}.png"
            (root / work).parent.mkdir(parents=True, exist_ok=True)
            Image.new("L", (40, 30), value).save(root / work)
            b = {"bundle_id": f"aihub74|{stem}", "code": code, "split": split,
                 "members": [{"code": code, "source": "aihub74", "stem": stem, "work_path": work}]}
            if half:
                b["eval_half"] = half
            bundles.append(b)
            labels.append({"stem": stem, "code": code, "split": split, "work_path": work, "source": "aihub74",
                           "food_xmin": "2", "food_ymin": "2", "food_xmax": "30", "food_ymax": "20"})
    labels += [{"stem": f"t{i}", "code": c, "split": "train", "work_path": f"work1024/{c}/t{i}.png", "source": "aihub74"}
               for i, c in enumerate(train)]
    with open(root / "labels.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, FIELDS, restval="")
        w.writeheader()
        w.writerows(labels)
    manifest = tmp_path / "manifest.json"
    record = {"manifest_sha256": write_json(manifest, {"bundles": bundles}),
              "inputs": {"labels_csv": v2eval.sha256_file(root / "labels.csv")}, "split_version": "test-v2"}
    freeze = tmp_path / "freeze.json"
    return freeze, write_json(freeze, record), manifest, root


class Fake:
    """회색 값으로 사진을 알아보고 `answers[값]` 코드에 가장 높은 점수를 준다. 연 사진 값을 기록한다."""

    def __init__(self, name, precision, codes, answers, bias=None):
        self.seen = []
        self.model = v2eval.Model(name, precision, codes, self.preprocess, self.logits)
        self.answers, self.bias = answers, bias or {}

    def preprocess(self, im, box):
        assert box == (2, 2, 30, 20)
        value = int(np.asarray(im)[0, 0])
        self.seen.append(value)
        return np.array([[value]], dtype=np.float32)

    def logits(self, x):
        out = np.zeros((len(x), len(self.model.codes)))
        for i, v in enumerate(x[:, 0].astype(int)):
            out[i, self.model.codes.index(self.answers.get(v, self.model.codes[-1]))] = 2.0
            for code, b in self.bias.items():
                out[i, self.model.codes.index(code)] += b
        return out


def test_diagnosis_half_only(tmp_path):
    """T28: P3 입력은 진단 절반뿐이다. 게이트 절반과 val 사진은 막힌 경로이고 열지 않는다. 열려 하면 코드 2다."""
    freeze, sha, manifest, root = _v2(tmp_path, {"diagnosis": ["E0", "E1", "E2"], "gate": ["E0", "E1"], "val": ["E3"]})
    data = v2eval.load(freeze, sha, manifest, root, "diagnosis")
    assert [r["stem"] for r in data["rows"]] == ["diagnosis001", "diagnosis002", "diagnosis003"]
    assert data["blocked"] == {"work1024/E0/gate004.png", "work1024/E1/gate005.png", "work1024/E3/val006.png"}
    fakes = {n: Fake(n, p, V3_CODES if n == "v3" else B8_CODES, {1: "E0", 2: "E1", 3: "E2"}) for n, p in p3.MODELS}
    result = p3.measure(data, {n: f.model for n, f in fakes.items()})
    assert all(sorted(f.seen) == [1, 2, 3] for f in fakes.values())
    assert result["opened_images"] == 9 and result["blocked_opened"] == 0 and result["blocked_images"] == 3
    assert result["rates"]["B8"] == {"correct": 3, "total": 3, "precision": "INT8"}
    with pytest.raises(GuardError) as e:
        v2eval.Opener(root, data["blocked"])("work1024/E0/gate004.png")
    assert e.value.code == INPUT_REJECTED


def test_v2_inputs_pinned(tmp_path):
    """동결 기록 SHA, manifest SHA, labels.csv SHA가 다르면 코드 4다. 진단 절반에 74번이 아닌 사진이 있으면 코드 2다."""
    freeze, sha, manifest, root = _v2(tmp_path, {"diagnosis": ["E0"], "gate": ["E1"]})
    with pytest.raises(GuardError) as e:
        v2eval.load(freeze, "0" * 64, manifest, root, "diagnosis")
    assert e.value.code == INPUT_PIN_MISMATCH
    for path in (manifest, root / "labels.csv"):
        original = path.read_bytes()
        path.write_bytes(original + b"\n")
        with pytest.raises(GuardError) as e:
            v2eval.load(freeze, sha, manifest, root, "diagnosis")
        assert e.value.code == INPUT_PIN_MISMATCH
        path.write_bytes(original)
    doc = json.loads(manifest.read_text(encoding="utf-8"))
    doc["bundles"][0]["members"][0]["source"] = "aihub71564"
    record = json.loads(freeze.read_text(encoding="utf-8"))
    record["manifest_sha256"] = write_json(manifest, doc)
    with pytest.raises(GuardError) as e:
        v2eval.load(freeze, write_json(freeze, record), manifest, root, "diagnosis")
    assert e.value.code == INPUT_REJECTED
    # 핀에 `Classifier`가 읽는 세 파일이 모두 없으면 모델을 열기 전에 코드 2다.
    with pytest.raises(GuardError) as e:
        v2eval.load_model("v3", "FP32", tmp_path, {"model.onnx": "0" * 64})
    assert e.value.code == INPUT_REJECTED and "preprocess.json" in str(e.value)


def _p3_doc(b8_ok: int, v3_ok: int = 5) -> dict:
    return {"rates": {"B8": {"correct": b8_ok, "total": 10, "precision": "INT8"},
                      "v3": {"correct": v3_ok, "total": 10, "precision": "FP32"}}}


def test_verdict_from_p1_and_p3(tmp_path):
    """T27 연결: P1 출력의 (B8 마스크, v3) 값과 P3 (B8 INT8, v3)로 판정표를 찾는다. P3 B8≥v3 경계는 같은 값이다.
    P1 회복은 마스크 값으로 본다. 다시 계산한 P1 회복이 P1 출력의 판정과 다르면 코드 2다."""
    p1_doc = {"p1": p1.diagnose(bundle(spread(n_ok_b8=10, n_ok_v3=20, total=40)), rules())}
    for b8_ok, expected in ((5, "domain"), (4, "weights")):
        result = p3.verdict(_p3_doc(b8_ok), p1_doc, rules())
        assert result["p1_recovered"] is False and result["verdict"] == expected
        assert result["p3_b8_ge_v3"] is (expected == "domain")
    # 마스크 전 10/40(−25.0%p)은 미회복이고 마스크 뒤 18/40(−5.0%p)은 회복이다. 마스크 값을 읽어야 "사전 확장"이다.
    masked = {"p1": p1.diagnose(bundle(spread(n_ok_b8=10, n_ok_v3=20, total=40, masked_extra=8)), rules())}
    assert masked["p1"]["full"]["b8"]["correct"] == 10 and masked["p1"]["full"]["b8_masked"]["correct"] == 18
    result = p3.verdict(_p3_doc(5), masked, rules())
    assert result["p1_recovered"] is True and result["verdict"] == "dictionary_expansion"
    masked["p1"]["recovered"] = False
    with pytest.raises(GuardError) as e:
        p3.verdict(_p3_doc(5), masked, rules())
    assert e.value.code == INPUT_REJECTED


def test_p4_prior_correction(tmp_path):
    """P4: 신규 클래스 쪽으로 기운 점수를 사전확률 보정으로 되돌리고, 가장 작은 최적 τ를 v2 val에서 고른다. test는 열지 않는다."""
    val = ["E0", "E1", "E2", "E3", "N0"]
    freeze, sha, manifest, root = _v2(tmp_path, {"val": val, "diagnosis": ["E0"], "gate": ["E1"]},
                                      train=["N0"] * 50 + ["E0", "E1", "E2", "E3", "N1"])
    data = v2eval.load(freeze, sha, manifest, root, "val")
    assert len(data["blocked"]) == 2 and data["train_counts"]["N0"] == 50
    # B8은 기존 음식 사진(1-4)에서 정답에 2.0, N0에 3.0을 준다. N0 사진(5)은 맞힌다.
    b8 = Fake("B8", "INT8", B8_CODES, {1: "E0", 2: "E1", 3: "E2", 4: "E3", 5: "N0"}, bias={"N0": 3.0})
    v3 = Fake("v3", "FP32", V3_CODES, {1: "E0", 2: "E1", 3: "E2", 4: "E0"})
    result = p4.measure(data, {"B8": b8.model, "v3": v3.model}, rules())
    assert sorted(b8.seen) == [1, 2, 3, 4, 5] and sorted(v3.seen) == [1, 2, 3, 4]
    assert result["b8_raw"]["correct"] == 0 and result["v3"]["correct"] == 3
    assert result["b8_adjusted"] == {"correct": 4, "total": 4, "precision": "INT8"}
    # 점수 차는 1.0이고 ln 50 ≈ 3.91이므로 τ·3.91 > 1.0이 되는 가장 작은 τ는 0.30이다.
    assert result["best_tau_percent"] == 30 and result["tau_grid_percent"] == [-200, 200, 5]
    assert result["reference"]["adjusted_ge_v3"] is True and result["reference"]["rule"] is None
    assert result["new_class_top1"]["total"] == 1 and result["blocked_opened"] == 0


def test_p4_negative_tau(tmp_path):
    """P4: 신규 클래스가 드물고 기존 클래스가 흔한데 B8이 신규 쪽으로 기울면 τ<0에서 회복한다(W1 F1)."""
    val = ["E0", "E1", "E2", "E3", "N0"]
    freeze, sha, manifest, root = _v2(tmp_path, {"val": val}, train=["E0", "E1", "E2", "E3"] * 50 + ["N0", "N1"])
    data = v2eval.load(freeze, sha, manifest, root, "val")
    b8 = Fake("B8", "INT8", B8_CODES, {1: "E0", 2: "E1", 3: "E2", 4: "E3", 5: "N0"}, bias={"N0": 3.0})
    v3 = Fake("v3", "FP32", V3_CODES, {1: "E0", 2: "E1", 3: "E2", 4: "E3"})
    result = p4.measure(data, {"B8": b8.model, "v3": v3.model}, rules())
    assert result["b8_raw"]["correct"] == 0 and result["b8_adjusted"]["correct"] == 4
    assert result["best_tau_percent"] == -30
    assert next(t for t in result["table"] if t["tau_percent"] == 80)["existing396"] == 0
