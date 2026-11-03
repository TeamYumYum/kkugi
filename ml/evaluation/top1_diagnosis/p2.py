"""P2 크롭 규칙 진단(S15P31E101-433 플랜 2.4, 427 플랜 2.4).

B8에 v3의 크롭 규칙을 적용한 팔과 B8 자체 규칙 팔의 기존79 S1을 비교한다. 크롭 규칙은 `preprocess.json`의
`CROP_KEYS`이고, 정규화(mean·std)는 B8 값을 그대로 쓴다. 두 규칙이 같으면 한 번만 추론해 두 팔에 쓴다.
크롭은 411과 같게 탐지 상자 좌표를 반올림한 뒤 여백을 더한다. 자기 규칙 팔의 Top1은 411 벡터 Top1과 대조해 보고한다.
판정은 `guard.judge.p2_preprocessing_effect`(규칙 `diagnosis.p2_change_permille`)로 한다. 추론은 CPU onnxruntime이다.

    cd ml && python -m evaluation.top1_diagnosis.p2 --s411 <out-v1> --stage-summary-sha <SHA256> \\
        --model <B8 폴더> --rule-model <v3 폴더> --out <결과.json> --ledger <원장> --run-id <ID>
"""

from __future__ import annotations

import argparse
import dataclasses
import json
import sys
from collections.abc import Callable
from pathlib import Path

import numpy as np
from PIL import Image, ImageOps

from evaluation.classifier_runtime import Preprocess
from guard import judge
from guard import rules as rules_mod
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError, run_cli
from guard.judge import Rate
from guard.paths import reject_sealed

from . import common, s411
from .p1 import PRECISION, rate_doc, top1

CROP_KEYS = ("input_size", "resize_short", "center_crop", "interpolation", "exif_transpose", "training_crop")
# 411은 모든 모델의 탐지 영역을 여백 0.1로 잘랐다(411 플랜 2.4). 이 값으로 411 상자를 재현하는지 확인한다.
S411_MARGIN = 0.1

Predictor = Callable[[np.ndarray], np.ndarray]


def crop_rule(pre: dict) -> dict:
    missing = [k for k in CROP_KEYS if k not in pre]
    if missing:
        raise GuardError(INPUT_REJECTED, f"preprocess.json에 크롭 규칙 항목이 없다: {missing}")
    return {k: pre[k] for k in CROP_KEYS}


def arm_preprocess(model_pre: dict, rule_pre: dict) -> Preprocess:
    """크롭 항목은 `rule_pre`, 정규화와 나머지는 모델 값이다."""
    return Preprocess.from_json({**model_pre, **crop_rule(rule_pre)})


def effective_box(raw_box: list, size: tuple[int, int], margin: float) -> list[int]:
    """411 `eff`: 좌표를 먼저 반올림하고 여백을 더해 이미지 안으로 자른다. 8px 미만이면 사진 전체다."""
    w, h = size
    x0, y0, x1, y1 = [int(round(float(v))) for v in raw_box]
    mx, my = (x1 - x0) * margin, (y1 - y0) * margin
    cx0, cy0 = max(0, int(round(x0 - mx))), max(0, int(round(y0 - my)))
    cx1, cy1 = min(w, int(round(x1 + mx))), min(h, int(round(y1 + my)))
    if cx1 - cx0 < 8 or cy1 - cy0 < 8:
        return [0, 0, w, h]
    return [cx0, cy0, cx1, cy1]


def roi_input(geom: dict, pre: Preprocess) -> np.ndarray:
    """영역 하나의 (1, 3, H, W) 입력. 사진 SHA와 정방향 크기, 411 상자 재현을 먼저 확인한다."""
    path = Path(geom["image_path"])
    reject_sealed(path)
    if s411.sha256_file(path) != geom["image_sha256"]:
        raise GuardError(INPUT_PIN_MISMATCH, f"사진 SHA가 411 기록과 다르다: {geom['roi_id']}")
    with Image.open(path) as im:
        im = ImageOps.exif_transpose(im) if pre.exif_transpose else im
        im = im.convert("RGB")
    if list(im.size) != list(geom["upright_size"]):
        raise GuardError(INPUT_PIN_MISMATCH, f"정방향 크기가 411 기록과 다르다: {geom['roi_id']}")
    if effective_box(geom["raw_box"], im.size, S411_MARGIN) != geom["effective_box"]:
        raise GuardError(INPUT_PIN_MISMATCH, f"411 상자를 재현하지 못했다: {geom['roi_id']}")
    crop = im.crop(tuple(effective_box(geom["raw_box"], im.size, pre.crop_margin)))
    return dataclasses.replace(pre, exif_transpose=False)(crop, None)


def run_arm(rois: list[dict], pre: Preprocess, predict: Predictor) -> dict[str, list[float]]:
    return {g["roi_id"]: [float(v) for v in predict(roi_input(g, pre))[0]] for g in rois}


def measure(bundle: dict, rules: dict, model_pre: dict, alt_pre: dict, predict: Predictor) -> dict:
    """자기 규칙 팔과 대체 규칙 팔의 기존79 S1, 411 재현 대조, P2 판정."""
    codes = bundle["codes"]["B8"]
    existing = set(bundle["codes"]["v3"])
    foods = [f for f in bundle["foods"] if f["name"] in existing]
    rois = [bundle["rois"][f["roi"]] for f in foods if f["roi"] is not None and not f["not_run"]]
    own_rule, alt_rule = crop_rule(model_pre), crop_rule(alt_pre)
    identical = own_rule == alt_rule
    own = run_arm(rois, arm_preprocess(model_pre, model_pre), predict)
    alt = own if identical else run_arm(rois, arm_preprocess(model_pre, alt_pre), predict)

    def arm_rate(scores: dict[str, list[float]]) -> Rate:
        ok = sum(1 for f in foods if f["roi"] in scores and codes[top1(scores[f["roi"]])] == f["name"])
        return Rate(ok, len(foods), PRECISION["B8"])

    stored = bundle["vectors"]["B8"]
    mismatched = sorted(r for r in own if top1(own[r]) != top1(stored[r]))
    max_diff = max((abs(a - b) for r in own for a, b in zip(own[r], stored[r])), default=0.0)
    own_rate, alt_rate = arm_rate(own), arm_rate(alt)
    return {
        "change_permille": int(rules_mod.require(rules, "diagnosis", "p2_change_permille")),
        "crop_rule_own": own_rule, "crop_rule_alt": alt_rule, "rules_identical": identical,
        "model_runs": len(rois) * (1 if identical else 2),
        "own": rate_doc(own_rate), "alt": rate_doc(alt_rate),
        "preprocessing_effect": judge.p2_preprocessing_effect(alt_rate, own_rate, rules),
        "reproduction_411": {"rois": len(own), "top1_mismatch": mismatched, "max_abs_score_diff": max_diff},
        "per_roi": {r: {"own_top1": codes[top1(own[r])], "alt_top1": codes[top1(alt[r])],
                        "s411_top1": codes[top1(stored[r])]} for r in sorted(own)},
    }


def onnx_predictor(folder: Path, codes: list[str], pins: dict[str, str]) -> Predictor:
    """B8 모델 폴더를 411 핀과 대조하고 CPU onnxruntime 세션을 연다. 출력은 softmax 확률(float64)이다."""
    from evaluation.classifier_runtime import Classifier

    for name, expected in pins.items():
        if s411.sha256_file(folder / name) != expected:
            raise GuardError(INPUT_PIN_MISMATCH, f"모델 파일 {name}이 411 핀과 다르다: {folder}")
    clf = Classifier(folder)
    if [c.code for c in clf.classes] != codes:
        raise GuardError(INPUT_PIN_MISMATCH, "모델 클래스 순서가 411 코드 순서와 다르다")

    def predict(x: np.ndarray) -> np.ndarray:
        logits = clf.session.run(None, {clf.input_name: x})[0].astype(np.float64)
        logits -= logits.max(axis=1, keepdims=True)
        p = np.exp(logits)
        return p / p.sum(axis=1, keepdims=True)

    return predict


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="P2 크롭 규칙 진단")
    common.add_s411_args(parser)
    common.add_common_args(parser)
    parser.add_argument("--model", required=True, help="B8 모델 폴더(int8)")
    parser.add_argument("--rule-model", required=True, help="크롭 규칙을 빌려 올 v3 모델 폴더")
    args = parser.parse_args(argv)
    model, rule_model = Path(args.model), Path(args.rule_model)

    def compute(rules: dict) -> dict:
        bundle = s411.load(args.s411, args.stage_summary_sha)
        rule_path = rule_model / "preprocess.json"
        if s411.sha256_file(rule_path) != bundle["model_pins"]["v3"]["preprocess.json"]:
            raise GuardError(INPUT_PIN_MISMATCH, f"v3 preprocess.json이 411 핀과 다르다: {rule_path}")
        predict = onnx_predictor(model, bundle["codes"]["B8"], bundle["model_pins"]["B8"])
        model_pre = json.loads((model / "preprocess.json").read_text(encoding="utf-8"))
        alt_pre = json.loads(rule_path.read_text(encoding="utf-8"))
        inputs = {**bundle["inputs"], "model_pins": bundle["model_pins"]["B8"],
                  "rule_preprocess": bundle["model_pins"]["v3"]["preprocess.json"]}
        return {"inputs": inputs, "p2": measure(bundle, rules, model_pre, alt_pre, predict)}

    doc = common.run(args, "S2-P2", [model, rule_model], compute)
    p2 = doc["p2"]
    print({k: p2[k] for k in ("rules_identical", "own", "alt", "preprocessing_effect", "model_runs")},
          {"top1_mismatch": len(p2["reproduction_411"]["top1_mismatch"]),
           "max_abs_score_diff": p2["reproduction_411"]["max_abs_score_diff"]})


if __name__ == "__main__":
    sys.exit(run_cli(main))
