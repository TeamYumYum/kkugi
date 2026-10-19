"""분류기 오프라인 평가(S15P31E101-87, REQ-ADMIN-11).

두 가지 평가를 한다.

    # 1) 데이터셋 고정 분할(기본 test)에서 top-1·top-5·혼동 상위 20쌍. 라벨 상자 크롭(학습 조건)과 전체 사진(서빙 조건)을 모두 잴 수 있다
    python ml/evaluation/eval_classifier.py split --model C:/aihub/runs/convnext_t_384 --dataset C:/aihub/datasets/aihub74-val-v1 --out C:/aihub/evals/split
    python ml/evaluation/eval_classifier.py split ... --no-box

    # 2) photo_meal 라벨(실사용 사진)을 전체 사진으로 추론해 preds.jsonl을 만들고 채점한다. 400종 안/밖과 확신도 임계값 곡선을 함께 낸다
    python ml/evaluation/eval_classifier.py photos --model C:/aihub/runs/convnext_t_384 --labels photo_meal/data/phone/labels.jsonl --out C:/aihub/evals/phone

분류기는 그램을 내지 않으므로 그램·kcal 지표는 보고하지 않는다. 결과는 `--out` 폴더의 JSON과 표준 출력에 남기고,
`MLFLOW_TRACKING_URI`가 있으면 run 지표로도 기록한다(없으면 건너뜀).
"""

from __future__ import annotations

import argparse
import csv
import json
import logging
import os
import sys
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np
from PIL import Image

from classifier_runtime import Box, Classifier
from photo_meal.dataset import Sample, load_dataset
from photo_meal.scoring import match_score, normalize

log = logging.getLogger("eval_classifier")
THRESHOLDS = [round(t * 0.1, 1) for t in range(10)]  # 0.0 ~ 0.9


# ----------------------------------------------------------------------------- split


def _box_from_row(r: dict) -> Box | None:
    for prefix in ("food", "dish"):
        vals = [r.get(f"{prefix}_{k}", "") for k in ("xmin", "ymin", "xmax", "ymax")]
        if all(v != "" for v in vals):
            return tuple(int(v) for v in vals)  # type: ignore[return-value]
    return None


def eval_split(clf: Classifier, dataset_dir: Path, split: str, use_box: bool, batch_size: int, limit: int | None) -> dict:
    code_to_idx = {c.code: c.index for c in clf.classes}
    rows = [r for r in csv.DictReader(open(dataset_dir / "labels.csv", encoding="utf-8")) if r["split"] == split and r["code"] in code_to_idx]
    if limit:
        rows = rows[:limit]
    if not rows:
        raise ValueError(f"분할 {split!r}에 모델 클래스에 속하는 사진이 없다")
    correct1 = correct5 = 0
    confusion: Counter[tuple[int, int]] = Counter()
    per_class_total: Counter[int] = Counter()
    per_class_correct: Counter[int] = Counter()
    for i in range(0, len(rows), batch_size):
        batch = rows[i:i + batch_size]
        images = [Image.open(dataset_dir / r["work_path"]) for r in batch]
        boxes = [_box_from_row(r) if use_box else None for r in batch]
        proba = clf.predict_proba(images, boxes)
        for im in images:
            im.close()
        top5 = np.argsort(-proba, axis=1)[:, :5]
        for r, t5 in zip(batch, top5):
            y = code_to_idx[r["code"]]
            per_class_total[y] += 1
            if t5[0] == y:
                correct1 += 1
                per_class_correct[y] += 1
            else:
                confusion[(y, int(t5[0]))] += 1
            if y in t5:
                correct5 += 1
        if (i // batch_size) % 20 == 0:
            log.info("  %d/%d", min(i + batch_size, len(rows)), len(rows))
    n = len(rows)
    worst = sorted(per_class_total, key=lambda c: per_class_correct[c] / per_class_total[c])[:20]
    return {
        "split": split, "input": "label-box crop" if use_box else "full image", "n": n, "classes": len(per_class_total),
        "top1": correct1 / n, "top5": correct5 / n,
        "confusion_top20": [{"true": clf.classes[t].name, "pred": clf.classes[p].name, "true_code": clf.classes[t].code,
                             "pred_code": clf.classes[p].code, "count": c} for (t, p), c in confusion.most_common(20)],
        "worst_classes": [{"code": clf.classes[c].code, "name": clf.classes[c].name,
                           "acc": per_class_correct[c] / per_class_total[c], "n": per_class_total[c]} for c in worst],
    }


# ----------------------------------------------------------------------------- photos


def vocab_match(sample: Sample, class_names: list[str]) -> str | None:
    """정답 음식명이 클래스 이름과 어떻게 겹치는지. 'exact'(정확·별칭 일치), 'partial'(부분 문자열, 채점기와 같은 기준), None.

    부분 일치는 '김밥' ⊂ '일반김밥'처럼 맞힐 수 있는 경우와 '방울토마토' ⊃ '토마토'처럼 느슨한 경우를 모두 포함하므로,
    보고서는 exact 집계를 기본으로 두고 partial은 참고로 적는다.
    """
    best = 0
    for gt in sample.items:
        for cname in class_names:
            best = max(best, match_score(gt, cname))
    return {2: "exact", 1: "partial", 0: None}[best]


def in_vocab(sample: Sample, class_names: list[str]) -> bool:
    return vocab_match(sample, class_names) is not None


def _name_prf(samples: list[Sample], preds: dict[str, list[dict]]) -> dict:
    """채점기와 같은 1:1 배정으로 음식명 P/R/F1만 센다(total_only 샘플 제외)."""
    from photo_meal.scoring import assign

    tp = fp = fn = 0
    for s in samples:
        if s.total_only:
            continue
        items = preds.get(s.id, [])
        matched = assign(s.items, items)
        tp += len(matched)
        fp += len(items) - len(matched)
        fn += len(s.items) - len(matched)
    p = tp / (tp + fp) if tp + fp else 0.0
    r = tp / (tp + fn) if tp + fn else 0.0
    f1 = 2 * p * r / (p + r) if p + r else 0.0
    return {"tp": tp, "fp": fp, "fn": fn, "precision": round(p, 4), "recall": round(r, 4), "f1": round(f1, 4)}


def eval_photos(clf: Classifier, labels: Path, out: Path, top_k: int, with_serving_kcal: bool) -> dict:
    samples = load_dataset(labels, check_images=True)
    class_names = [c.name for c in clf.classes]
    table, top1_pred = [], {}
    for s in samples:
        with Image.open(s.image) as im:
            proba = clf.predict_proba([im])[0]
        top = clf.topk(proba[None], top_k)[0]
        table.append({"id": s.id, "image": s.image.name, "gt": [g.name for g in s.items], "total_only": s.total_only,
                      "in_vocab": in_vocab(s, class_names), "vocab_match": vocab_match(s, class_names),
                      "top": [{"code": c.code, "name": c.name, "prob": round(p, 4)} for c, p in top]})
        top1_pred[s.id] = top[0]
    # 예측 JSONL(채점기 입력). 임계값 없는 top-1 한 개
    out.mkdir(parents=True, exist_ok=True)
    preds_rows = []
    for s in samples:
        c, p = top1_pred[s.id]
        item = {"name": c.name, "prob": round(p, 4), "code": c.code}
        if with_serving_kcal and c.kcal is not None:
            item.update({"estimated_grams": c.serving_g, "kcal": c.kcal})
        preds_rows.append({"id": s.id, "detected_items": [item], "error": None})
    (out / "preds.jsonl").write_text("\n".join(json.dumps(r, ensure_ascii=False) for r in preds_rows), encoding="utf-8")

    # 400종 안/밖 집계와 임계값 곡선(이름 P/R/F1만)
    def preds_at(thr: float, subset: list[Sample]) -> dict[str, list[dict]]:
        return {s.id: ([{"name": top1_pred[s.id][0].name}] if top1_pred[s.id][1] >= thr else []) for s in subset}

    scored = [s for s in samples if not s.total_only]
    exact = [s for s in scored if vocab_match(s, class_names) == "exact"]
    partial = [s for s in scored if vocab_match(s, class_names) == "partial"]
    inside = exact + partial
    outside = [s for s in scored if s not in inside]
    curve = [{"threshold": t, **_name_prf(scored, preds_at(t, scored))} for t in THRESHOLDS]
    result = {
        "labels": str(labels), "photos": len(samples), "total_only": sum(1 for s in samples if s.total_only),
        "scored": len(scored), "in_vocab": len(inside), "in_vocab_exact": len(exact), "in_vocab_partial": len(partial),
        "out_of_vocab": len(outside),
        "name_metrics_all": _name_prf(scored, preds_at(0.0, scored)),
        "name_metrics_in_vocab": _name_prf(inside, preds_at(0.0, inside)),
        "name_metrics_in_vocab_exact": _name_prf(exact, preds_at(0.0, exact)),
        "name_metrics_out_of_vocab": _name_prf(outside, preds_at(0.0, outside)),
        "threshold_curve": curve,
        "high_confidence_out_of_vocab": [t for t in table if not t["in_vocab"] and not t["total_only"] and t["top"][0]["prob"] >= 0.5],
        "table": table,
    }
    (out / "photos_result.json").write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
    return result


# ----------------------------------------------------------------------------- 공통


def _log_mlflow(kind: str, result: dict, model_dir: Path) -> None:
    uri = os.environ.get("MLFLOW_TRACKING_URI")
    if not uri:
        log.info("MLFLOW_TRACKING_URI 없음: MLflow 기록 건너뜀")
        return
    try:
        import mlflow

        mlflow.set_tracking_uri(uri)
        mlflow.set_experiment("vision-classifier-eval")
        with mlflow.start_run(run_name=f"{kind}:{model_dir.name}"):
            mlflow.set_tags({"model_dir": str(model_dir), "kind": kind})
            if kind == "split":
                mlflow.log_metrics({"top1": result["top1"], "top5": result["top5"], "n": result["n"]})
                mlflow.log_params({"split": result["split"], "input": result["input"]})
            else:
                m = result["name_metrics_all"]
                mlflow.log_metrics({"name_f1": m["f1"], "name_precision": m["precision"], "name_recall": m["recall"],
                                    "in_vocab": result["in_vocab"], "out_of_vocab": result["out_of_vocab"]})
    except Exception as e:  # noqa: BLE001 - 서버가 죽어 있어도 평가 결과는 유효하다
        log.warning("MLflow 기록 실패(%s): %s", uri, e)


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sub = p.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("split", help="데이터셋 분할 평가")
    s.add_argument("--model", required=True, type=Path)
    s.add_argument("--dataset", required=True, type=Path)
    s.add_argument("--split", default="test")
    s.add_argument("--no-box", action="store_true", help="라벨 상자 없이 전체 사진으로 평가(서빙 조건)")
    s.add_argument("--batch-size", type=int, default=16)
    s.add_argument("--limit", type=int)
    s.add_argument("--out", required=True, type=Path)
    q = sub.add_parser("photos", help="photo_meal 라벨 사진 평가")
    q.add_argument("--model", required=True, type=Path)
    q.add_argument("--labels", required=True, type=Path)
    q.add_argument("--top-k", type=int, default=3)
    q.add_argument("--with-serving-kcal", action="store_true", help="예측에 1인분 kcal을 넣어 참고용 합계 지표를 본다")
    q.add_argument("--out", required=True, type=Path)
    a = p.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s", stream=sys.stdout)
    clf = Classifier(a.model)
    if a.cmd == "split":
        result = eval_split(clf, a.dataset, a.split, not a.no_box, a.batch_size, a.limit)
        a.out.mkdir(parents=True, exist_ok=True)
        name = f"split_{a.split}_{'full' if a.no_box else 'box'}.json"
        (a.out / name).write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
        log.info("%s %s: n=%d top-1 %.4f top-5 %.4f → %s", result["split"], result["input"], result["n"], result["top1"], result["top5"], a.out / name)
        _log_mlflow("split", result, a.model)
    else:
        result = eval_photos(clf, a.labels, a.out, a.top_k, a.with_serving_kcal)
        m, mi, me, mo = (result["name_metrics_all"], result["name_metrics_in_vocab"], result["name_metrics_in_vocab_exact"],
                         result["name_metrics_out_of_vocab"])
        log.info("사진 %d장(채점 %d, 클래스 안 %d[정확 %d·부분 %d] / 밖 %d)", result["photos"], result["scored"],
                 result["in_vocab"], result["in_vocab_exact"], result["in_vocab_partial"], result["out_of_vocab"])
        log.info("음식명 F1 전체 %.3f | 안(정확) %.3f | 안(정확+부분) %.3f | 밖 %.3f", m["f1"], me["f1"], mi["f1"], mo["f1"])
        log.info("임계값 곡선: %s", " ".join(f"{c['threshold']}:{c['f1']:.2f}" for c in result["threshold_curve"]))
        log.info("채점기 입력 preds.jsonl과 photos_result.json → %s", a.out)
        _log_mlflow("photos", result, a.model)
    return 0


if __name__ == "__main__":
    sys.exit(main())
