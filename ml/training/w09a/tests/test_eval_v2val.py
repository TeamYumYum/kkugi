"""v2 val 평가(플랜 2.6, D13). test 사진을 열지 않고, 지표 분모와 개선 판정이 규칙과 같은지 본다."""

from __future__ import annotations

import json

import numpy as np
import pytest

pytest.importorskip("onnxruntime")
pytest.importorskip("torch")

from guard.exit_codes import INPUT_REJECTED, GuardError  # noqa: E402
from guard.ledger import Ledger  # noqa: E402
from training.w09a import eval_v2val  # noqa: E402
from training.w09a.tests.conftest import CODES, convert, sha, tiny_model_dir, write_union  # noqa: E402


def _crops(path, rows):
    path.write_text("".join(json.dumps(r) + "\n" for r in rows), encoding="utf-8")
    return path


def test_topk_hits_ties_lowest_index():
    logits = np.array([[1.0, 1.0, 0.0], [0.0, 0.2, 0.9]], dtype=np.float32)
    assert eval_v2val.topk_hits(logits, [0, 1], 2) == (1, 2)  # 동점은 낮은 색인이 Top1
    assert eval_v2val.topk_hits(logits, [1, 0], 1) == (0, 0)


def test_val_only_and_metrics(tmp_path):
    """D13: val 사진만 열고, 탐지 크롭 분모는 대응 상자가 있는 val 사진이다. 기존396은 v3 코드(병합 반영)만 센다."""
    u = write_union(tmp_path)
    ds = convert(tmp_path, u)
    crops = _crops(tmp_path / "crops.jsonl", [
        {"source": "aihub74", "stem": "v1", "split": "val", "code": CODES[2], "work_path": f"work1024/{CODES[2]}/v1.jpg",
         "det_box": [0, 0, 30, 30], "iou": 0.5, "score": 0.1}])
    rows = eval_v2val.val_rows(ds["dir"], crops)
    assert [r["stem"] for r in rows] == ["v0", "v1"] and rows[1]["det_box"] == (0, 0, 30, 30) and rows[0]["det_box"] is None

    def preprocess(im, box):  # 색으로 클래스를 맞히되, 탐지 상자 크롭은 틀리게 한다
        idx = round((im.getpixel((50, 40))[0] - 40) / 70)
        return np.array([[CODES.index(CODES[(idx + (1 if box == (0, 0, 30, 30) else 0)) % 3])]], dtype=np.float32)

    def logits(x):
        return np.eye(3, dtype=np.float32)[x[:, 0].astype(int)]

    opener = eval_v2val.Opener(u["union"], {r["work_path"] for r in rows})
    m = eval_v2val.evaluate(rows, CODES, {"01011001", "07014002"}, preprocess, logits, opener, batch_size=1, workers=1)
    assert m["gt_top1"] == {"correct": 2, "n": 2} and m["det_top1"] == {"correct": 0, "n": 1} and m["det_top5"]["correct"] == 1
    assert m["existing396_top1"] == {"correct": 2, "n": 2} and m["det_match"] == {"matched": 1, "n": 2}
    assert opener.opened == {r["work_path"] for r in rows}
    with pytest.raises(GuardError) as e:
        opener("work1024/01011002/d0.jpg")
    assert e.value.code == INPUT_REJECTED


def _argv(tmp_path, ds, crops, model_dir, pins, out, **over):
    v3 = tmp_path / "v3classes.json"
    if not v3.exists():
        v3.write_text(json.dumps([{"index": 0, "code": "01011001"}, {"index": 1, "code": "06013003"}]), encoding="utf-8")
    argv = ["--dataset", str(ds["dir"]), "--labels-sha", ds["labels_sha"], "--image-root", str(tmp_path / "union"),
            "--crop-source", str(crops), "--crop-source-sha", sha(crops), "--model-dir", str(model_dir),
            *[x for f, s in pins.items() for x in ("--pin", f"{f}={s}")], "--precision", over.get("precision", "FP"),
            "--stage", over.get("stage", "S4-eval"),
            "--existing-classes", str(v3), "--existing-classes-sha", sha(v3), "--name", "A0", "--workers", "1",
            "--out", str(out), "--ledger", str(tmp_path / "ledger.jsonl"), "--run-id", out.stem]
    return argv


def test_cli_rejects_test_rows_and_writes_ledger(tmp_path):
    """D13·D14: train·val이 아닌 행이 든 입력은 코드 2. 정상이면 결과와 원장 행이 생기고 열어 본 사진은 val 수와 같다."""
    u = write_union(tmp_path)
    ds = convert(tmp_path, u)
    crops = _crops(tmp_path / "crops.jsonl", [])
    pins = tiny_model_dir(tmp_path / "model")
    doc = eval_v2val.main(_argv(tmp_path, ds, crops, tmp_path / "model", pins, tmp_path / "e1.json"))
    assert doc["photos_opened"] == 2 and doc["precision"] == "FP" and doc["stage"] == "S4-eval"
    assert doc["metrics"]["existing396_top1"]["n"] == 2  # v0(01011001)와, 병합 06013003→07014002로 v1도 기존396이다
    row = [r for r in Ledger(tmp_path / "ledger.jsonl").rows() if r["stage"] == "S4-eval"][-1]
    assert row["output_sha"] == sha(tmp_path / "e1.json")

    labels = ds["dir"] / "labels.csv"
    text = labels.read_text(encoding="utf-8").splitlines()
    labels.write_text("\n".join(text + [text[-1].replace(",val,", ",test,")]) + "\n", encoding="utf-8")
    ds_bad = dict(ds, labels_sha=sha(labels))
    with pytest.raises(GuardError) as e:
        eval_v2val.main(_argv(tmp_path, ds_bad, crops, tmp_path / "model", pins, tmp_path / "e2.json"))
    assert e.value.code == INPUT_REJECTED and not (tmp_path / "e2.json").exists()

    with pytest.raises(GuardError) as e:  # 모델 핀은 세 파일 모두
        eval_v2val.main([a for a in _argv(tmp_path, ds, crops, tmp_path / "model", {"model.onnx": pins["model.onnx"]},
                                          tmp_path / "e3.json")])
    assert e.value.code == INPUT_REJECTED


def test_precision_checked_against_graph(tmp_path):
    """리뷰 F7: INT8 표시는 동적 int8 연산이 있는 그래프만, FP 표시는 그 연산이 없는 그래프만 받는다. 단계 이름은 인자다."""
    from evaluation.latency import quantize

    u = write_union(tmp_path)
    ds = convert(tmp_path, u)
    crops = _crops(tmp_path / "crops.jsonl", [])
    fp_pins = tiny_model_dir(tmp_path / "model")
    quantize(tmp_path / "model", tmp_path / "int8")
    q_pins = {f: sha(tmp_path / "int8" / f) for f in fp_pins}
    assert eval_v2val.check_precision(tmp_path / "int8" / "model.onnx", "INT8") == sorted(eval_v2val.INT8_OPS)
    assert eval_v2val.check_precision(tmp_path / "model" / "model.onnx", "FP") == []
    doc = eval_v2val.main(_argv(tmp_path, ds, crops, tmp_path / "int8", q_pins, tmp_path / "q.json", precision="INT8",
                                stage="S4-eval-b8"))
    assert doc["stage"] == "S4-eval-b8" and doc["precision"] == "INT8"
    for model, pins, claim, out in (("int8", q_pins, "FP", "x1.json"), ("model", fp_pins, "INT8", "x2.json")):
        with pytest.raises(GuardError) as e:
            eval_v2val.main(_argv(tmp_path, ds, crops, tmp_path / model, pins, tmp_path / out, precision=claim))
        assert e.value.code == INPUT_REJECTED and not (tmp_path / out).exists()


def test_crop_source_val_code_mismatch(tmp_path):
    """리뷰 F8: 크롭 원천 val 행의 코드가 평가 행과 다르면 코드 2다."""
    u = write_union(tmp_path)
    ds = convert(tmp_path, u)
    crops = _crops(tmp_path / "crops.jsonl", [
        {"source": "aihub74", "stem": "v1", "split": "val", "code": CODES[0], "work_path": f"work1024/{CODES[2]}/v1.jpg",
         "det_box": [0, 0, 30, 30], "iou": 0.5, "score": 0.1}])
    with pytest.raises(GuardError) as e:
        eval_v2val.val_rows(ds["dir"], crops)
    assert e.value.code == INPUT_REJECTED


def test_cpu_budget_and_ort_threads(tmp_path):
    """434 CPU 재발 방지 C1·C2: onnxruntime 세션은 인자 스레드 수를 쓰고, 전처리·연산 스레드 합계는 예산 이하여야 한다."""
    pins = tiny_model_dir(tmp_path / "model")
    sess = eval_v2val.ort_session(tmp_path / "model" / "model.onnx", 3)
    opts = sess.get_session_options()
    assert opts.intra_op_num_threads == 3 and opts.inter_op_num_threads == 1
    eval_v2val.check_cpu(40, 8, 48)
    for workers, threads, budget in ((41, 8, 48), (0, 8, 48), (8, 0, 48), (40, 8, 49), (100, 92, 200)):
        with pytest.raises(GuardError) as e:
            eval_v2val.check_cpu(workers, threads, budget)
        assert e.value.code == INPUT_REJECTED

    u = write_union(tmp_path)
    ds = convert(tmp_path, u)
    crops = _crops(tmp_path / "crops.jsonl", [])
    doc = eval_v2val.main(_argv(tmp_path, ds, crops, tmp_path / "model", pins, tmp_path / "c1.json") + ["--ort-threads", "2"])
    assert doc["cpu"] == {"workers": 1, "ort_threads": 2, "budget": 48}
    default = eval_v2val.main(_argv(tmp_path, ds, crops, tmp_path / "model", pins, tmp_path / "c0.json"))
    assert default["cpu"]["ort_threads"] == 8  # 인자를 주지 않으면 연산 스레드는 8이다
    assert set(doc["runtime"]) == {"cpu_count", "env"} and "OMP_NUM_THREADS" in doc["runtime"]["env"]
    for extra, out in ((["--ort-threads", "48"], "c2.json"), (["--cpu-budget", "49"], "c3.json")):
        with pytest.raises(GuardError) as e:  # 예산을 넘는 요청과 예산 자체를 키우는 요청은 출력 없이 거부(H1)
            eval_v2val.main(_argv(tmp_path, ds, crops, tmp_path / "model", pins, tmp_path / out) + extra)
        assert e.value.code == INPUT_REJECTED and not (tmp_path / out).exists()
