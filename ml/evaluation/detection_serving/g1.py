"""G1: 탐지 크롭 분류 정확도 게이트(criteria-g1.json)와 서빙 탐지 코드의 품질 재채점.

탐지·크롭·분류는 `ai/app/services`의 서빙 코드를 그대로 부른다. 그래서 이 수치는 등록할 파일과 서빙 코드의 것이다.
실행(저장소 루트, ai 의존성이 깔린 환경):
    python ml/evaluation/detection_serving/g1.py --sample val-sample2.json --images val2 \
        --detector <model.onnx·detector.json 폴더> --classifier <분류 모델 폴더> --out results/g1.json
"""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(REPO / "ai"))

from app.model_loader import LoadedModel  # noqa: E402
from app.services import vision_detect, vision_service  # noqa: E402

MARGINS = (0.0, 0.05, 0.10)


def _sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _area(b) -> float:
    return max(0.0, b[2] - b[0]) * max(0.0, b[3] - b[1])


def _inter(a, b) -> float:
    return max(0.0, min(a[2], b[2]) - max(a[0], b[0])) * max(0.0, min(a[3], b[3]) - max(a[1], b[1]))


def covers(gt, box) -> tuple[bool, bool]:
    """(IoU 0.5 이상, IoU 0.5 이상이거나 정답의 0.8 이상을 포함하고 면적이 정답의 4배 이하)"""
    inter = _inter(gt, box)
    iou = inter / (_area(gt) + _area(box) - inter + 1e-9) >= 0.5
    return iou, iou or (inter / _area(gt) >= 0.8 and _area(box) <= 4 * _area(gt))


def main() -> None:
    p = argparse.ArgumentParser()
    for name in ("--sample", "--images", "--detector", "--classifier", "--out"):
        p.add_argument(name, required=True)
    args = p.parse_args()

    sample = json.loads(Path(args.sample).read_text(encoding="utf-8"))
    vision_service.set_model(LoadedModel("nyamnyam-vision", "g1", "local", args.classifier, "cache"))
    vision_service.set_detector(LoadedModel("nyamnyam-vision-detector", "g1", "local", args.detector, "cache"))
    vision, detector = vision_service._vision, vision_service._detector
    assert vision is not None and detector is not None
    index_of = {c.code: c.index for c in vision.classes}

    n = iou_hit = cover_hit = multi = zero = boxes = 0
    unknown_code = 0
    rows = []
    for name in sample["sample"]:
        item = sample["items"][name]
        data = (Path(args.images) / name).read_bytes()
        upright, undo = vision_service._open_upright(data)
        dets = detector.detect(upright)
        n += 1
        boxes += len(dets)
        multi += len(dets) >= 2
        zero += len(dets) == 0
        flags = [covers(item["gt_box"], (d.x0, d.y0, d.x1, d.y1)) for d in dets]
        iou_hit += any(f[0] for f in flags)
        cover_hit += any(f[1] for f in flags)
        chosen = next((d for d, f in zip(dets, flags) if f[1]), None)  # dets는 점수 내림차순이다
        if chosen is None:
            continue
        if item["code"] not in index_of:
            unknown_code += 1
            continue
        truth = index_of[item["code"]]
        row = {"name": name, "whole": [c.food.index for c in vision.predict(data, 3)], "truth": truth}
        for margin in MARGINS:
            crop = upright.crop(vision_detect.crop_rect(chosen, upright.size, margin))
            if undo is not None:
                crop = crop.transpose(undo)
            row[f"crop_{margin:.2f}"] = [c.food.index for c in vision.classify(crop, 3)]
        rows.append(row)
        if len(rows) % 100 == 0:
            print(len(rows), flush=True)

    def acc(key: str, k: int) -> float:
        return round(sum(r["truth"] in r[key][:k] for r in rows) / len(rows), 4)

    whole = {"top1": acc("whole", 1), "top3": acc("whole", 3)}
    crops = {f"{m:.2f}": {"top1": acc(f"crop_{m:.2f}", 1), "top3": acc(f"crop_{m:.2f}", 3)} for m in MARGINS}
    best = max(MARGINS, key=lambda m: (crops[f"{m:.2f}"]["top3"], -m))
    chosen_acc = crops[f"{best:.2f}"]
    result = {
        "schema": "detection-serving-g1-result-v1",
        "pins": {
            "detector_model_sha256": _sha(Path(args.detector) / "model.onnx"),
            "detector_json": json.loads((Path(args.detector) / "detector.json").read_text(encoding="utf-8")),
            "classifier_model_sha256": _sha(Path(args.classifier) / "model.onnx"),
        },
        "detection": {
            "n": n,
            "iou_recall": round(iou_hit / n, 4),
            "cover_recall_m1": round(cover_hit / n, 4),
            "multi_box_share_m2": round(multi / n, 4),
            "zero_share_m3": round(zero / n, 4),
            "boxes_mean": round(boxes / n, 3),
        },
        "g1": {
            "subset": len(rows),
            "excluded_unknown_code": unknown_code,
            "whole": whole,
            "crop_by_margin": crops,
            "chosen_margin": best,
            "pass_top3": chosen_acc["top3"] >= whole["top3"] - 0.030,
            "pass_top1": chosen_acc["top1"] >= whole["top1"] - 0.050,
        },
    }
    result["g1"]["passed"] = result["g1"]["pass_top3"] and result["g1"]["pass_top1"]
    Path(args.out).write_text(json.dumps(result, ensure_ascii=False, indent=1) + "\n", encoding="utf-8", newline="\n")
    print(json.dumps({k: result[k] for k in ("detection", "g1")}, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
