"""eval_classifier: 분할 평가와 photo_meal 사진 평가(400종 안/밖, 임계값 곡선). 상수 ONNX로 결정적으로 검사한다."""

from __future__ import annotations

import csv
import json
from pathlib import Path

from PIL import Image

import eval_classifier as ec
from classifier_runtime import Classifier
from tests.test_classifier_runtime import make_constant_onnx


def _dataset(tmp: Path) -> Path:
    d = tmp / "ds"
    (d / "work1024").mkdir(parents=True)
    fields = ["stem", "set_id", "code", "split", "raw_path", "work_path", "raw_w", "raw_h", "work_w", "work_h",
              "dish_xmin", "dish_ymin", "dish_xmax", "dish_ymax", "food_xmin", "food_ymin", "food_xmax", "food_ymax", "multi_food"]
    with open(d / "labels.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=fields)
        w.writeheader()
        for ci in range(3):
            code = f"0101100{ci}"
            (d / "work1024" / code).mkdir()
            for k in range(2):
                stem = f"s_{code}_{k}"
                Image.new("RGB", (100, 80)).save(d / "work1024" / code / f"{stem}.jpg")
                w.writerow({"stem": stem, "set_id": stem, "code": code, "split": "test", "raw_path": "", "work_path": f"work1024/{code}/{stem}.jpg",
                            "raw_w": 400, "raw_h": 320, "work_w": 100, "work_h": 80, "dish_xmin": 5, "dish_ymin": 5, "dish_xmax": 95, "dish_ymax": 75,
                            "food_xmin": 20, "food_ymin": 15, "food_xmax": 80, "food_ymax": 65, "multi_food": 0})
    return d


def test_split_eval_on_tiny_onnx(tmp_path: Path):
    clf = Classifier(make_constant_onnx(tmp_path / "m", 3, favored=1))  # 항상 음식1
    r = ec.eval_split(clf, _dataset(tmp_path), "test", use_box=True, batch_size=4, limit=None)
    assert r["n"] == 6 and r["classes"] == 3
    assert r["top1"] == 2 / 6 and r["top5"] == 1.0  # 클래스 3개라 top-5는 항상 맞는다
    pairs = {(c["true"], c["pred"]): c["count"] for c in r["confusion_top20"]}
    assert pairs == {("음식0", "음식1"): 2, ("음식2", "음식1"): 2}
    assert r["worst_classes"][0]["acc"] == 0.0 and r["input"] == "label-box crop"
    r2 = ec.eval_split(clf, _dataset(tmp_path / "b"), "test", use_box=False, batch_size=4, limit=3)
    assert r2["input"] == "full image" and r2["n"] == 3


def test_photos_eval_splits_in_and_out_of_vocab_and_threshold_curve(tmp_path: Path):
    clf = Classifier(make_constant_onnx(tmp_path / "m", 3, favored=1))  # 항상 음식1, 확신도 약 0.98
    d = tmp_path / "photos"
    (d / "images").mkdir(parents=True)
    for i in range(4):
        Image.new("RGB", (120, 90)).save(d / "images" / f"p{i}.jpg")
    rows = [
        {"id": "p0", "image": "images/p0.jpg", "meal_type": "LUNCH", "items": [{"name": "음식1"}]},             # 안, 정답
        {"id": "p1", "image": "images/p1.jpg", "meal_type": "LUNCH", "items": [{"name": "음식2(구이)"}]},       # 안, 오답
        {"id": "p2", "image": "images/p2.jpg", "meal_type": "SNACK", "items": [{"name": "바나나", "grams": 100}]},  # 밖
        {"id": "p3", "image": "images/p3.jpg", "meal_type": "LUNCH", "kind": "multi", "total_only": True, "total_kcal": 700, "items": []},
    ]
    (d / "labels.jsonl").write_text("\n".join(json.dumps(r, ensure_ascii=False) for r in rows), encoding="utf-8")
    r = ec.eval_photos(clf, d / "labels.jsonl", tmp_path / "out", top_k=3, with_serving_kcal=True)
    assert r["photos"] == 4 and r["total_only"] == 1 and r["scored"] == 3 and r["in_vocab"] == 2 and r["out_of_vocab"] == 1
    assert r["in_vocab_exact"] == 2 and r["in_vocab_partial"] == 0  # '음식2(구이)'는 괄호를 떼면 정확 일치
    assert r["name_metrics_in_vocab"]["tp"] == 1 and r["name_metrics_in_vocab"]["precision"] == 0.5
    assert r["name_metrics_in_vocab_exact"] == r["name_metrics_in_vocab"]
    assert r["name_metrics_out_of_vocab"]["tp"] == 0 and r["name_metrics_out_of_vocab"]["fp"] == 1
    assert r["name_metrics_all"]["f1"] == round(2 * (1 / 3) * (1 / 3) / (2 / 3), 4)
    curve = r["threshold_curve"]
    assert [c["threshold"] for c in curve] == ec.THRESHOLDS
    assert all(curve[i]["precision"] <= curve[i + 1]["precision"] or curve[i + 1]["tp"] == 0 for i in range(len(curve) - 1))
    assert all(curve[i]["recall"] >= curve[i + 1]["recall"] for i in range(len(curve) - 1))
    assert [t["id"] for t in r["high_confidence_out_of_vocab"]] == ["p2"]

    # 확신도가 낮은 모델(로짓 0.5 → 약 0.45)에서는 0.5 이상 임계값에서 예측이 모두 탈락해 recall이 0으로 떨어진다
    low = Classifier(make_constant_onnx(tmp_path / "m2", 3, favored=1, logit=0.5))
    r2 = ec.eval_photos(low, d / "labels.jsonl", tmp_path / "out2", top_k=3, with_serving_kcal=False)
    by_t = {c["threshold"]: c for c in r2["threshold_curve"]}
    assert by_t[0.4]["recall"] > 0 and by_t[0.5]["recall"] == 0 and by_t[0.5]["tp"] == 0
    assert r2["high_confidence_out_of_vocab"] == []  # 0.45 < 0.5라 '높은 확신도' 목록에 들지 않는다
    preds = [json.loads(l) for l in (tmp_path / "out" / "preds.jsonl").read_text(encoding="utf-8").splitlines()]
    assert len(preds) == 4 and preds[0]["detected_items"][0]["name"] == "음식1" and preds[0]["detected_items"][0]["kcal"] == 201.0
