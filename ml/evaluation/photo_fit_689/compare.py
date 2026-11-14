"""분류기 입력 맞춤 방식 비교(S15P31E101-689): 가운데 자르기(C)·패딩(P)·눌러 넣기(S)를 v2 val에서 잰다.

    cd ml && python -m evaluation.photo_fit_689.compare --dataset <변환기 출력> --labels-sha S --image-root <union 폴더> \\
        --crop-source <crop_source.jsonl> --crop-source-sha S --model-dir <INT8 모델 폴더> \\
        --pin model.onnx=S --pin classes.json=S --pin preprocess.json=S --expect-c-gt 11994,13502 \\
        --out <결과.json> --ledger L --run-id R

서빙은 사진 전체를 짧은 변 기준으로 줄인 뒤 가운데 정사각형만 분류한다. 그래서 가로로 긴 사진의 양 끝 음식이 빠진다.
사진마다 한 번만 디코드해 세 방식 × 두 조건(전체 사진, 정답 상자 크롭)의 입력 6개를 만들고, 방식마다 따로 배치를 돌린다.
동적 INT8은 배치 전체로 양자화 척도를 정하므로, C의 정답 크롭은 `eval_v2val`(배치 32, 같은 행 순서)과 같은 값이 나와야 한다.
val 사진만 연다(`eval_v2val.Opener`). 실행 틀은 `training.w09a.common.run`이다(봉인 경로 거부, 규칙 대조, 원장 행, 코드 커밋 기록). 비교 방법과 채택 기준은 플랜 `plans/S15P31E101-689.md` 2장 B에 결과 전에 고정했다.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
from evaluation.classifier_runtime import Preprocess
from guard.exit_codes import INPUT_REJECTED, GuardError
from PIL import Image, ImageOps
from training.w09a import common, eval_v2val

JIRA = "S15P31E101-689"

MODES = ("C", "P", "S")
CONDITIONS = ("whole", "gt")
KS = (1, 3, 5)


def _normalize(im: Image.Image, pre: Preprocess) -> np.ndarray:
    x = (np.asarray(im, dtype=np.float32) / 255.0 - np.array(pre.mean, dtype=np.float32)) / np.array(pre.std, dtype=np.float32)
    return x.transpose(2, 0, 1)[None]


def fit(im: Image.Image, pre: Preprocess, mode: str) -> np.ndarray:
    """RGB 사진 하나를 정사각형 입력(1, 3, c, c)으로 맞춘다. C는 `Preprocess.__call__`의 리사이즈·크롭과 같다."""
    c = pre.center_crop
    if mode == "C":
        w, h = im.size
        s = pre.resize_short
        ow, oh = (s, int(s * h / w)) if w <= h else (int(s * w / h), s)
        im = im.resize((max(1, ow), max(1, oh)), pre._resample())
        left, top = int(round((im.width - c) / 2.0)), int(round((im.height - c) / 2.0))
        return _normalize(im.crop((left, top, left + c, top + c)), pre)
    if mode == "S":
        return _normalize(im.resize((c, c), pre._resample()), pre)
    if mode == "P":
        w, h = im.size
        ow, oh = (c, int(c * h / w)) if w >= h else (int(c * w / h), c)
        im = im.resize((max(1, ow), max(1, oh)), pre._resample())
        x = np.zeros((1, 3, c, c), dtype=np.float32)  # 정규화 뒤 0 = 평균색
        left, top = int(round((c - im.width) / 2.0)), int(round((c - im.height) / 2.0))
        x[:, :, top:top + im.height, left:left + im.width] = _normalize(im, pre)
        return x
    raise ValueError(f"모르는 방식: {mode}")


def inputs_for(im: Image.Image, box, pre: Preprocess) -> dict[tuple[str, str], np.ndarray]:
    """디코드한 사진 하나에서 (조건, 방식)별 입력 6개를 만든다. EXIF 회전과 상자 여백은 평가 런타임과 같다."""
    if pre.exif_transpose:
        im = ImageOps.exif_transpose(im)
    im = im.convert("RGB")
    crops = {"whole": im, "gt": im.crop(pre.crop_box(box, im.size)) if box is not None else im}
    return {(cond, mode): fit(crops[cond], pre, mode) for cond in CONDITIONS for mode in MODES}


def metrics(logits: dict[str, np.ndarray], truth: list[int]) -> dict:
    """방식별 Top-k 맞힌 수와, C 대비 Top1이 바뀐 사진 수(C만 맞힘 / 그 방식만 맞힘)."""
    t = np.asarray(truth)
    out: dict = {}
    top1 = {}
    for mode, lg in logits.items():
        order = np.argsort(-lg, axis=1, kind="stable")[:, :max(KS)]
        hit = order == t[:, None]
        top1[mode] = hit[:, 0]
        out[mode] = {f"top{k}": int(hit[:, :k].any(axis=1).sum()) for k in KS} | {"n": len(t)}
    for mode in logits:
        if mode != "C":
            out[mode]["only_c"] = int((top1["C"] & ~top1[mode]).sum())
            out[mode]["only_this"] = int((~top1["C"] & top1[mode]).sum())
    return out


def window(rows: list, offset: int, limit: int | None, batch_size: int) -> list:
    """`rows[offset:offset+limit]`. 동적 INT8은 배치마다 양자화 척도를 정하므로 `offset`은 배치 크기의 배수여야 한다."""
    if offset < 0 or offset % batch_size:
        raise GuardError(INPUT_REJECTED, f"--offset {offset}은 0 이상이고 배치 크기 {batch_size}의 배수여야 한다")
    return rows[offset:][:limit]


def run(rows: list[dict], pre: Preprocess, logits_fn, opener, batch_size: int, workers: int, log=print) -> dict[tuple[str, str], np.ndarray]:
    def prep(r: dict):
        with opener(r["work_path"]) as im:
            return inputs_for(im, r["gt_box"], pre)

    out: dict[tuple[str, str], list[np.ndarray]] = {(c, m): [] for c in CONDITIONS for m in MODES}
    started = time.time()
    with ThreadPoolExecutor(workers) as ex:
        for i in range(0, len(rows), batch_size):
            batch = list(ex.map(prep, rows[i:i + batch_size]))
            for key in out:
                out[key].append(np.asarray(logits_fn(np.concatenate([b[key] for b in batch], axis=0)), dtype=np.float32))
            if (i // batch_size) % 50 == 0:
                log(f"{i + len(batch)}/{len(rows)} {time.time() - started:.0f}s", flush=True)
    return {k: np.concatenate(v, axis=0) for k, v in out.items()}


def main(argv: list[str] | None = None) -> dict:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    for name in ("--dataset", "--labels-sha", "--image-root", "--crop-source", "--crop-source-sha", "--model-dir", "--out"):
        p.add_argument(name, required=True)
    p.add_argument("--pin", action="append", default=[], help="모델 폴더 파일=SHA256. 세 파일 모두")
    p.add_argument("--expect-c-gt", help="C 정답 크롭 Top1,Top5 기대값(627 결과 11994,13502). 다르면 reproduced가 false")
    p.add_argument("--batch-size", type=int, default=32)
    p.add_argument("--workers", type=int, default=12, help="전처리 스레드 수")
    p.add_argument("--ort-threads", type=int, default=32, help="onnxruntime 연산 스레드 수")
    p.add_argument("--offset", type=int, default=0, help="이 행부터 잰다. 배치 크기의 배수. 나눠 실행할 때 쓴다")
    p.add_argument("--limit", type=int, help="시작 행부터 이 수의 val 행만 잰다(시험 실행·나눠 실행용)")
    p.add_argument("--stage", default="S8-eval", help="원장 단계 이름")
    common.add_common_args(p)
    args = p.parse_args(argv)
    pins = dict(x.split("=", 1) for x in args.pin)
    if sorted(pins) != sorted(eval_v2val.MODEL_FILES):
        raise GuardError(INPUT_REJECTED, f"모델 핀은 {eval_v2val.MODEL_FILES} 세 파일이어야 한다")
    eval_v2val.check_cpu(args.workers, args.ort_threads, common.CPU_BUDGET)
    model_dir, dataset = Path(args.model_dir), Path(args.dataset)

    def compute(_rules: dict):
        inputs = {"labels_csv": common.pin(dataset / "labels.csv", args.labels_sha, "변환기 labels.csv"),
                  "crop_source": common.pin(args.crop_source, args.crop_source_sha, "크롭 원천"),
                  "model": {f: common.pin(model_dir / f, pins[f], f) for f in eval_v2val.MODEL_FILES}}
        eval_v2val.check_precision(model_dir / "model.onnx", "INT8")
        all_rows = eval_v2val.val_rows(dataset, Path(args.crop_source))
        rows = window(all_rows, args.offset, args.limit, args.batch_size)
        classes = sorted(json.loads((model_dir / "classes.json").read_text(encoding="utf-8")), key=lambda c: c["index"])
        pos = {c["code"]: i for i, c in enumerate(classes)}
        truth = [pos[r["code"]] for r in rows]
        pre = Preprocess.from_json(json.loads((model_dir / "preprocess.json").read_text(encoding="utf-8")))
        opener = eval_v2val.Opener(Path(args.image_root), {r["work_path"] for r in rows})
        started = time.time()
        logits = run(rows, pre, eval_v2val.onnx_logits(model_dir / "model.onnx", args.ort_threads), opener,
                     args.batch_size, args.workers)
        found = {cond: metrics({m: logits[(cond, m)] for m in MODES}, truth) for cond in CONDITIONS}
        reproduced = None
        if args.expect_c_gt:
            top1, top5 = (int(v) for v in args.expect_c_gt.split(","))
            reproduced = (found["gt"]["C"]["top1"], found["gt"]["C"]["top5"]) == (top1, top5)
        opened = sorted(opener.opened)
        doc = {"inputs": inputs, "offset": args.offset, "limit": args.limit,
               "val_rows_total": len(all_rows), "batch_size": args.batch_size,
               "cpu": {"workers": args.workers, "ort_threads": args.ort_threads},
               "seconds": round(time.time() - started, 1), "metrics": found,
               "expect_c_gt": args.expect_c_gt, "reproduced": reproduced, "photos_opened": len(opened),
               "photos_opened_sha256": hashlib.sha256("\n".join(opened).encode("utf-8")).hexdigest()}
        return doc, []

    doc = common.run(args, args.stage, [args.out], [args.dataset, args.image_root, args.crop_source, args.model_dir],
                     compute, jira=JIRA)
    print(json.dumps({"metrics": doc["metrics"], "reproduced": doc["reproduced"]}, ensure_ascii=False))
    return doc


if __name__ == "__main__":
    sys.exit(common.cli(main))
