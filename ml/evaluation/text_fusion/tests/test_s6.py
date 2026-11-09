"""G2-S6 결합 비교 도구(S15P31E101-560 S1~S6). 점수와 사진은 모두 합성이다. 텍스트 모델은 가짜 점수기로 바꾼다."""

from __future__ import annotations

import json

import numpy as np
import pytest
from PIL import Image

from evaluation.text_fusion import fusion, s6_val
from evaluation.text_fusion.tests.conftest import BASE, IDS, dictionary
from guard import rules as rules_mod
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError

W10 = fusion.rule_of(rules_mod.load(rules_mod.DEFAULT_RULES))
A, B, C, D, E, F = BASE[10:16]
X = "local-name:v1:연근조림"
THREADS = {k: "4" for k in ("OMP_NUM_THREADS", "MKL_NUM_THREADS", "OPENBLAS_NUM_THREADS", "NUMEXPR_NUM_THREADS")}


class FakeText:
    """가짜 텍스트 점수기. `prepare`는 크롭 폭을 픽셀 배열에 담고, 호출은 그 폭으로 사례를 찾아 점수를 낸다."""

    def __init__(self, fn):
        self.fn = fn

    def prepare(self, im):
        return np.array([[im.width - 1]], dtype=np.float32)

    def __call__(self, pixels):
        return np.stack([self.fn(int(i)) for i in pixels[:, 0]])


def test_adoption_boundary():
    """S1: n 1,000에서 결합이 5장 덜 맞으면 5‰라 채택, 6장이면 미채택. 결합이 더 맞으면 채택이다."""
    assert s6_val.adoption(900, 895, 1000, 5)["adopted"] is True
    r = s6_val.adoption(900, 894, 1000, 5)
    assert r["adopted"] is False and r["drop"] == 6 and r["drop_permille"] == 6.0
    assert s6_val.adoption(900, 903, 1000, 5)["adopted"] is True
    with pytest.raises(GuardError) as e:
        s6_val.adoption(0, 0, 0, 5)
    assert e.value.code == INPUT_REJECTED


def _scores(ids: list[str], ranking: list[str]) -> np.ndarray:
    out = np.zeros(len(ids))
    for rank, i in enumerate(ranking):
        out[ids.index(i)] = 10.0 - rank
    return out


def _run(cases: list[tuple[str, list[str], list[str]]], codes=None, text_cols=None):
    """cases: (정답, 분류기 순위 앞부분, 텍스트 순위 앞부분). 크롭 이미지의 폭으로 행을 구별한다."""
    codes = codes or BASE
    rows = [{"source": "aihub74", "stem": f"s{i}", "code": t, "gt_box": None} for i, (t, _, _) in enumerate(cases)]

    def crop(r):
        return Image.new("RGB", (int(r["stem"][1:]) + 1, 1))

    def tensor(im):
        return np.array([[im.width - 1]], dtype=np.float32)

    def logits(x):
        return np.stack([_scores(codes, cases[int(i)][1]) for i in x[:, 0]])

    texts = FakeText(lambda i: _scores(IDS, cases[i][2])[:text_cols])
    return s6_val.evaluate(rows, codes, dictionary(), W10, crop, tensor, logits, texts, batch_size=2, workers=1)


def test_metrics_and_slot():
    """S2: 행마다 결합하고 지표를 센다. 결합 1위는 분류기 1위이고, 결합 Top5 = 분류기 Top5 − 잃은 것 + 얻은 것이다.

    원코드로 바뀌는 슬롯과 확장 이름으로 바뀌는 슬롯을 함께 두고, 얻은 것(2)과 잃은 것(1)의 수를 다르게 둔다(리뷰 K4).
    """
    m, rows = _run([
        (E, [A, B, C, D, E], [X]),  # 확장 이름이 5위를 차지해 정답 E를 잃는다
        (X, [A, B, C, D, E], [X]),  # 분류기가 낼 수 없는 정답 X를 얻는다
        (A, [A, B, C, D, E], [E, B]),  # 텍스트 최상위가 분류기 5위라 그대로다
        (F, [A, B, C, D, E], [F]),  # 원코드 F가 5위를 차지해 정답 F를 얻는다(확장 이름이 아닌 교체)
    ])
    assert [r["fused_top5"] for r in rows] == [[A, B, C, D, X], [A, B, C, D, X], [A, B, C, D, E], [A, B, C, D, F]]
    assert m["classifier_top5"] == {"correct": 2, "n": 4} and m["fused_top5"] == {"correct": 3, "n": 4}
    assert m["classifier_top1"]["correct"] == 1 and m["fused_top1"]["correct"] == 1
    assert m["text_top1"]["correct"] == 2 and m["text_top5"]["correct"] == 2
    assert m["slot_replaced"]["correct"] == 3 and m["slot_extension"]["correct"] == 2
    assert m["gain"]["correct"] == 2 and m["loss"]["correct"] == 1
    assert rows[0]["id"] == "aihub74:s0" and rows[0]["text_slot"] == X


def test_rejects_mismatch():
    """S3: 분류기 클래스가 사전 원코드와 다르거나, 텍스트 점수 열 수가 사전과 다르면 코드 2다.

    CPU 합계(수치 라이브러리 스레드 포함)가 예산을 넘거나, 예산이 48을 넘거나, 스레드 환경 변수가 빠지면 코드 2다.
    텍스트 런타임 버전이 overlay lock과 다르면 코드 2다(리뷰 K2·K4·K5).
    """
    for kwargs in ({"codes": BASE[:-1]}, {"text_cols": len(IDS) - 1}):
        with pytest.raises(GuardError) as e:
            _run([(A, [A, B, C, D, E], [X])], **kwargs)
        assert e.value.code == INPUT_REJECTED
    for args in ((8, 8, 0, 48), (16, 16, 17, 48), (8, 8, 4, 48, 29), (8, 8, 4, 49)):
        with pytest.raises(GuardError) as e:
            s6_val.check_cpu(*args)
        assert e.value.code == INPUT_REJECTED
    s6_val.check_cpu(8, 8, 4, 48)
    s6_val.check_cpu(8, 8, 4, 48, 28)
    assert s6_val.env_threads({**THREADS, "OMP_NUM_THREADS": "6"}) == 6
    for env in ({k: v for k, v in THREADS.items() if k != "MKL_NUM_THREADS"}, {**THREADS, "OMP_NUM_THREADS": "0"}):
        with pytest.raises(GuardError) as e:
            s6_val.env_threads(env)
        assert e.value.code == INPUT_REJECTED

    lock = json.loads(s6_val.TEXT_RUNTIME_LOCK.read_text(encoding="utf-8"))
    good = {"transformers": "4.46.3", "tokenizers": "0.20.3", "torch": lock["base"]["packages"]["torch"]}
    s6_val.check_runtime(lock, good)
    for m in good:
        with pytest.raises(GuardError) as e:
            s6_val.check_runtime(lock, {**good, m: "0.0"})
        assert e.value.code == INPUT_REJECTED


def _with_orientation(raw: Image.Image, orientation: int) -> Image.Image:
    exif = Image.Exif()
    exif[0x0112] = orientation
    path_bytes = __import__("io").BytesIO()
    raw.save(path_bytes, format="JPEG", exif=exif.tobytes(), quality=95)
    path_bytes.seek(0)
    return Image.open(path_bytes)


def test_crop_matches_434():
    """S5: 상자가 있는 행에서 도구의 크롭 + 분류기 전처리가 434 `Preprocess(raw, box)`와 같은 배열이다(리뷰 K4, 여백 포함)."""
    from evaluation.classifier_runtime import Preprocess

    pre = Preprocess.from_json({"input_size": 16, "resize_short": 18, "center_crop": 16, "interpolation": "bicubic",
                                "mean": [0.5, 0.5, 0.5], "std": [0.25, 0.25, 0.25], "exif_transpose": True,
                                "training_crop": {"margin": 0.1}})
    rng = np.random.default_rng(0)
    base = Image.fromarray(rng.integers(0, 255, (60, 80, 3), dtype=np.uint8))
    for orientation in (1, 6):
        raw = _with_orientation(base, orientation)
        for box in ((10, 12, 40, 50), (0, 0, 59, 59), None):
            assert np.array_equal(pre(s6_val.crop_region(raw, box, pre), None), pre(raw, box))
    assert s6_val.crop_region(base, (10, 10, 30, 30), pre).size == (24, 24)  # 여백 0.1이 양쪽에 붙는다


def test_reference_check():
    """S6: 434 기준 결과와 모델·labels·크롭 원천 SHA나 정밀도가 다르면 코드 4이고, Top1·Top5는 나란히 남긴다(리뷰 K3)."""
    inputs = {"labels_csv": "a" * 64, "crop_source": "b" * 64, "model": {"model.onnx": "c" * 64}}
    ref = {"precision": "INT8", "inputs": dict(inputs),
           "metrics": {"gt_top1": {"correct": 1, "n": 2}, "gt_top5": {"correct": 2, "n": 2}}}
    s6_val.check_reference(ref, inputs)
    for bad in ({**ref, "precision": "FP"}, {**ref, "inputs": {**inputs, "crop_source": "d" * 64}},
                {**ref, "inputs": {**inputs, "labels_csv": "d" * 64}},
                {**ref, "inputs": {**inputs, "model": {"model.onnx": "e" * 64}}}):
        with pytest.raises(GuardError) as e:
            s6_val.check_reference(bad, inputs)
        assert e.value.code == INPUT_PIN_MISMATCH
    m = {"classifier_top1": {"correct": 1, "n": 2}, "classifier_top5": {"correct": 2, "n": 2}}
    assert s6_val.reference_compare(ref, m)["same"] is True
    m["classifier_top5"] = {"correct": 1, "n": 2}
    out = s6_val.reference_compare(ref, m)
    assert out["same"] is False and out["top5"] == {"s6": {"correct": 1, "n": 2}, "434": {"correct": 2, "n": 2}}


def test_cli_val_only(tmp_path, monkeypatch):
    """S4: 합성 v2 val과 1,017클래스 작은 INT8 모델로 CLI를 돈다. val 사진만 열고 결과·행별 출력·원장 행을 함께 쓴다.

    FP 모델, 기준 결과와 다른 모델, 사전·SigLIP2 SHA 불일치, 스레드 환경 변수 누락, CPU 예산 초과는 출력 없이 거부한다.
    """
    pytest.importorskip("onnxruntime")
    pytest.importorskip("torch")
    from evaluation.latency import quantize
    from guard.ledger import Ledger
    from training.w09a.tests.conftest import convert, sha, tiny_model_dir, write_union

    u = write_union(tmp_path)
    ds = convert(tmp_path, u)
    crops = tmp_path / "crops.jsonl"
    crops.write_text("", encoding="utf-8")
    tiny_model_dir(tmp_path / "fp", codes=BASE)
    quantize(tmp_path / "fp", tmp_path / "int8")
    pins = {f: sha(tmp_path / "int8" / f) for f in ("model.onnx", "classes.json", "preprocess.json")}
    text_dir = tmp_path / "siglip"
    text_dir.mkdir()
    for f in s6_val.TEXT_MODEL_PINS:
        (text_dir / f).write_text(f, encoding="utf-8")
    monkeypatch.setattr(s6_val, "TEXT_MODEL_PINS", {f: sha(text_dir / f) for f in s6_val.TEXT_MODEL_PINS})
    seen = {}

    def fake_scorer(model_dir, texts, device, threads):
        seen.update(texts=len(texts), device=device, threads=threads)
        return FakeText(lambda _: _scores(IDS, [X]))

    monkeypatch.setattr(s6_val, "TEXT_SCORER", fake_scorer)
    for k, v in THREADS.items():
        monkeypatch.setenv(k, v)

    def reference(model: str, precision: str = "INT8") -> tuple[str, str]:
        path = tmp_path / f"ref-{model}-{precision}.json"
        doc = {"precision": precision, "inputs": {
            "labels_csv": ds["labels_sha"], "crop_source": sha(crops),
            "model": {f: sha(tmp_path / model / f) for f in ("model.onnx", "classes.json", "preprocess.json")}},
            "metrics": {"gt_top1": {"correct": 1, "n": 2}, "gt_top5": {"correct": 1, "n": 2}}}
        path.write_text(json.dumps(doc), encoding="utf-8")
        return str(path), sha(path)

    def argv(model: str, name: str, ref: tuple[str, str] | None = None) -> list[str]:
        model_pins = {f: sha(tmp_path / model / f) for f in ("model.onnx", "classes.json", "preprocess.json")}
        ref = ref or reference(model)
        return ["--dataset", str(ds["dir"]), "--labels-sha", ds["labels_sha"], "--image-root", str(u["union"]),
                "--crop-source", str(crops), "--crop-source-sha", sha(crops), "--model-dir", str(tmp_path / model),
                *[x for f, s in model_pins.items() for x in ("--pin", f"{f}={s}")], "--reference", ref[0],
                "--reference-sha", ref[1], "--text-model-dir", str(text_dir),
                "--device", "cpu", "--workers", "1", "--out", str(tmp_path / "res" / f"{name}.json"),
                "--rows-out", str(tmp_path / "res" / f"{name}-rows.jsonl"), "--ledger", str(tmp_path / "ledger.jsonl"),
                "--run-id", name]

    doc = s6_val.main(argv("int8", "s6"))
    assert seen == {"texts": len(IDS), "device": "cpu", "threads": 4}
    assert doc["photos_opened"] == 2 and doc["metrics"]["fused_top5"]["n"] == 2
    assert doc["adoption"]["n"] == 2 and doc["inputs"]["text_model_id"] == s6_val.TEXT_MODEL_ID
    assert doc["inputs"]["classifier_model_sha256"] == pins["model.onnx"]
    assert doc["inputs"]["text_runtime_sha256"] == sha(s6_val.TEXT_RUNTIME_LOCK) == doc["inputs"]["text_runtime_lock"]
    assert doc["reference_434"]["same"] is False and doc["reference_434"]["top5"]["434"] == {"correct": 1, "n": 2}
    assert doc["cpu"]["numeric_threads"] == 4 and set(doc["text_runtime"]) >= {"transformers", "tokenizers", "torch"}
    rows = [json.loads(line) for line in (tmp_path / "res" / "s6-rows.jsonl").read_text(encoding="utf-8").splitlines()]
    assert len(rows) == 2 and all(r["fused_top5"][-1] == X for r in rows)
    row = [r for r in Ledger(tmp_path / "ledger.jsonl").rows() if r["stage"] == "S6-W10"][-1]
    assert row["jira"] == "S15P31E101-560" and row["output_sha"] == sha(tmp_path / "res" / "s6.json")

    def rejected(name: str, extra: list[str], code: int, ref=None, model: str = "int8") -> None:
        with pytest.raises(GuardError) as e:
            s6_val.main(argv(model, name, ref) + extra)
        assert e.value.code == code and not (tmp_path / "res" / f"{name}.json").exists()

    rejected("s6-fp", [], INPUT_REJECTED, model="fp")  # 그래프가 FP라 규칙 정밀도(INT8)와 맞지 않는다
    rejected("s6-fp-ref", [], INPUT_PIN_MISMATCH, reference("fp", "FP"), model="fp")  # 기준 결과가 INT8이 아니다
    rejected("s6-ref", [], INPUT_PIN_MISMATCH, reference("fp"))  # 기준 결과의 모델이 다르다
    rejected("s6-cpu", ["--workers", "40"], INPUT_REJECTED)  # CPU 예산을 넘는 스레드 인자
    bad_dict = tmp_path / "dict.json"
    bad_dict.write_bytes(s6_val.dictionary_mod.DEFAULT_DICTIONARY.read_bytes() + b"\n")
    rejected("s6-dict", ["--dictionary", str(bad_dict)], INPUT_PIN_MISMATCH)  # 사전 SHA가 규칙 w10과 다르다
    (text_dir / "tokenizer.json").write_text("changed", encoding="utf-8")
    rejected("s6-text", [], INPUT_PIN_MISMATCH)  # SigLIP2 파일 SHA가 고정값과 다르다
    (text_dir / "tokenizer.json").write_text("tokenizer.json", encoding="utf-8")
    monkeypatch.delenv("OMP_NUM_THREADS")
    rejected("s6-env", [], INPUT_REJECTED)  # 수치 라이브러리 스레드 환경 변수가 없다
