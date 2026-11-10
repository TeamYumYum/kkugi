"""신규 클래스 val 평가(S15P31E101-436 플랜 2.7): 신규 이름별 Top1·Top5와 n, 오답의 상위 예측.

    python -m training.w09b.eval_new --dataset <compose 출력> --labels-sha S --image-root <compose 출력/root> \\
        --model-dir <모델 폴더> --pin model.onnx=S --pin classes.json=S --pin preprocess.json=S --precision FP|INT8 \\
        [--backend torch --torch-model M --checkpoint C --checkpoint-sha S] --name N --stage S7-eval-new \\
        --out <결과.json> --ledger L --run-id R

입력 행은 compose 출력의 val 행 가운데 classes.json `source`가 `aihub242`인 클래스의 행뿐이다. 정답 상자가 없어
전체 사진을 넣는다. 열어 본 사진 수와 목록 SHA를 결과에 남긴다. 기존 클래스 회귀는 `training.w09a.eval_v2val`로 잰다.
val n이 규칙 `judgement.new_class_min_n` 미만인 이름은 "표본 부족"으로 표시한다(427 T34).
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import sys
from collections import Counter
from pathlib import Path

import numpy as np

from guard import judge
from guard.exit_codes import INPUT_REJECTED, GuardError
from training.w09a import common
from training.w09a import eval_v2val as ev

JIRA = "S15P31E101-436"
NEW_SOURCE = "aihub242"


def new_val_rows(dataset: Path) -> tuple[list[dict], dict[str, str]]:
    """(신규 클래스 val 행, 신규 코드 → 이름). train·val이 아닌 행이 있으면 코드 2다."""
    classes = json.loads((dataset / "classes.json").read_text(encoding="utf-8"))
    new = {c: v["name"] for c, v in classes.items() if v.get("source") == NEW_SOURCE}
    if not new:
        raise GuardError(INPUT_REJECTED, "classes.json에 신규 클래스가 없다")
    rows = []
    with open(dataset / "labels.csv", encoding="utf-8", newline="") as f:
        for lab in csv.DictReader(f):
            if lab["split"] not in ("train", "val"):
                raise GuardError(INPUT_REJECTED, f"평가 입력에 train·val이 아닌 행이 있다: {lab['split']} {lab['stem']}")
            if lab["split"] == "val" and lab["code"] in new:
                rows.append({"source": lab["source"], "stem": lab["stem"], "code": lab["code"], "work_path": lab["work_path"],
                             "gt_box": None})
    if not rows:
        raise GuardError(INPUT_REJECTED, "신규 클래스 val 행이 없다")
    return sorted(rows, key=lambda r: (r["source"], r["stem"])), new


def per_class(logits: np.ndarray, rows: list[dict], codes: list[str], names: dict[str, str], rules: dict) -> dict:
    """신규 코드별 Top1·Top5와 n, 표본 부족 표시, Top1 오답의 상위 예측 5개."""
    pos = {c: i for i, c in enumerate(codes)}
    order = np.argsort(-logits, axis=1, kind="stable")[:, :5]
    out = {}
    for code in sorted(names):
        idx = [i for i, r in enumerate(rows) if r["code"] == code]
        t = pos[code]
        top1 = int(sum(order[i, 0] == t for i in idx))
        top5 = int(sum(t in order[i] for i in idx))
        wrong = Counter(codes[order[i, 0]] for i in idx if order[i, 0] != t)
        out[code] = {"name": names[code], "n": len(idx), "top1": top1, "top5": top5,
                     "sample_short": judge.sample_short(len(idx), rules),
                     "wrong_top1": [{"code": c, "count": n} for c, n in wrong.most_common(5)]}
    return out


def main(argv: list[str] | None = None) -> dict:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--dataset", required=True)
    parser.add_argument("--labels-sha", required=True)
    parser.add_argument("--image-root", required=True)
    parser.add_argument("--model-dir", required=True)
    parser.add_argument("--pin", action="append", default=[], help="모델 폴더 파일=SHA256. 세 파일 모두")
    parser.add_argument("--precision", required=True, choices=ev.PRECISIONS)
    parser.add_argument("--backend", choices=("onnx", "torch"), default="onnx")
    parser.add_argument("--torch-model")
    parser.add_argument("--checkpoint")
    parser.add_argument("--checkpoint-sha")
    parser.add_argument("--device", default="cuda")
    parser.add_argument("--name", required=True)
    parser.add_argument("--stage", required=True)
    parser.add_argument("--batch-size", type=int, default=32)
    parser.add_argument("--workers", type=int, default=8)
    parser.add_argument("--ort-threads", type=int, default=8)
    parser.add_argument("--cpu-budget", type=int, default=common.CPU_BUDGET)
    parser.add_argument("--out", required=True)
    common.add_common_args(parser)
    args = parser.parse_args(argv)
    pins = dict(p.split("=", 1) for p in args.pin)
    if sorted(pins) != sorted(ev.MODEL_FILES):
        raise GuardError(INPUT_REJECTED, f"모델 핀은 {ev.MODEL_FILES} 세 파일이어야 한다: {sorted(pins)}")
    if args.backend == "torch" and not (args.torch_model and args.checkpoint and args.checkpoint_sha):
        raise GuardError(INPUT_REJECTED, "torch 백엔드에는 --torch-model, --checkpoint, --checkpoint-sha가 필요하다")
    if args.backend == "torch" and args.precision != "FP":
        raise GuardError(INPUT_REJECTED, "torch 백엔드는 FP만 잰다")
    ev.check_cpu(args.workers, args.ort_threads, args.cpu_budget)
    model_dir, dataset, image_root = Path(args.model_dir), Path(args.dataset), Path(args.image_root)

    def compute(rules: dict):
        from evaluation.classifier_runtime import Preprocess

        inputs = {"labels_csv": common.pin(dataset / "labels.csv", args.labels_sha, "compose labels.csv"),
                  "classes_json": common.pin(dataset / "classes.json", None, "compose classes.json"),
                  "model": {f: common.pin(model_dir / f, pins[f], f) for f in ev.MODEL_FILES}}
        ev.check_precision(model_dir / "model.onnx", args.precision)
        if args.backend == "torch":
            inputs["checkpoint"] = common.pin(args.checkpoint, args.checkpoint_sha, "체크포인트")
        rows, names = new_val_rows(dataset)
        classes = sorted(json.loads((model_dir / "classes.json").read_text(encoding="utf-8")), key=lambda c: c["index"])
        codes = [c["code"] for c in classes]
        missing = sorted(set(names) - set(codes))
        if missing:
            raise GuardError(INPUT_REJECTED, f"모델 클래스에 없는 신규 코드: {missing}")
        preprocess = Preprocess.from_json(json.loads((model_dir / "preprocess.json").read_text(encoding="utf-8")))
        fn = (ev.onnx_logits(model_dir / "model.onnx", args.ort_threads) if args.backend == "onnx"
              else ev.torch_logits(args.torch_model, Path(args.checkpoint), len(codes), args.device, args.ort_threads))
        opener = ev.Opener(image_root, {r["work_path"] for r in rows})
        logits = ev.run_logits(rows, "gt_box", preprocess, fn, opener, args.batch_size, args.workers)
        result = per_class(logits, rows, codes, names, rules)
        opened = sorted(opener.opened)
        doc = {"inputs": inputs, "name": args.name, "precision": args.precision, "backend": args.backend,
               "cpu": {"workers": args.workers, "ort_threads": args.ort_threads, "budget": args.cpu_budget},
               "new_classes": result, "total": {"n": len(rows), "top1": sum(v["top1"] for v in result.values()),
                                                "top5": sum(v["top5"] for v in result.values())},
               "photos_opened": len(opened),
               "photos_opened_sha256": hashlib.sha256("\n".join(opened).encode("utf-8")).hexdigest()}
        return doc, []

    doc = common.run(args, args.stage, [args.out], [args.dataset, args.image_root, args.model_dir, args.checkpoint], compute,
                     jira=JIRA)
    print(json.dumps({c: {k: v[k] for k in ("name", "n", "top1", "top5")} for c, v in doc["new_classes"].items()},
                     ensure_ascii=False))
    return doc


if __name__ == "__main__":
    sys.exit(common.cli(main))
