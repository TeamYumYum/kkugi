"""G2-S6 결합 비교: v2 val 정답 크롭에서 분류기 INT8과 SigLIP2 텍스트 순위를 결합하고 W10 채택을 판정한다(S15P31E101-560).

    python -m evaluation.text_fusion.s6_val --dataset <변환기 출력> --labels-sha S --image-root <union 폴더> \\
        --crop-source <crop_source.jsonl> --crop-source-sha S --model-dir <후보 INT8 폴더> \\
        --pin model.onnx=S --pin classes.json=S --pin preprocess.json=S --reference <434 INT8 평가.json> \\
        --reference-sha S --text-model-dir <SigLIP2 폴더> --out <결과.json> --rows-out <행별.jsonl> --ledger L --run-id R

val 행과 정답 크롭은 434 `eval_v2val`과 같다. 그래서 같은 도구의 행 읽기·사진 열기 제한·세션·정밀도 검사를 그대로 쓴다.
`--reference`는 같은 후보를 434에서 잰 INT8 평가 결과다. 모델·labels·크롭 원천 SHA가 그 결과와 다르면 코드 4로 거부하고,
분류기 정답 크롭 Top1·Top5를 그 결과의 `gt_top1`·`gt_top5`와 나란히 남긴다.
두 모델은 분류기 크롭 규칙으로 자른 같은 영역을 받는다. 결합 규칙과 채택 조건은 커밋된 규칙의 `w10`에서만 읽는다.
채택은 (분류기 Top5 맞힌 수 − 결합 Top5 맞힌 수) × 1000 ≤ `max_drop_permille` × n이다.
분류기는 CPU onnxruntime, 텍스트 모델은 `--device`(서버 GPU0)에서 돈다. 서버에서는 `guard.gpu_launch`(단계 S6) 아래에서 실행한다.
텍스트 모델은 OWLv2 overlay(`ml/detection/env-lock.json`의 transformers·tokenizers와 기반 torch)에서만 돈다.
"""

from __future__ import annotations

import argparse
import hashlib
import importlib
import json
import os
import sys
from collections.abc import Callable
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
from PIL import Image, ImageOps

from evaluation.text_fusion import dictionary as dictionary_mod
from evaluation.text_fusion import fusion
from guard import rules as rules_mod
from guard.blocklist import write_outputs
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError
from guard.ledger import Ledger, now
from guard.paths import reject_sealed
from guard.rules import sha256_bytes
from training.w09a import common, eval_v2val

JIRA = "S15P31E101-560"
STAGE = "S6-W10"
TEXT_MODEL_ID = "google/siglip2-base-patch16-224@75de2d55ec2d0b4efc50b3e9ad70dba96a7b2fa2"
# 411 TEXT 모델 파일 SHA. 출처는 411 서버 전송 기록(Jira S15P31E101-411 기록, 로컬 `plans/vision-loop-main/
# local-siglip2-v1/transfer-receipt.json`)이고, Hugging Face revision 75de2d55의 같은 파일과도 같다. 서버 사본도 같아야 한다.
# 전송 기록의 7번째 파일 README.md는 실행에 쓰지 않아 뺐다.
TEXT_MODEL_PINS = {
    "config.json": "fe8b5fe6d5734360678fd71c11c21e1ea3364bd8598d34295d9206335973ffd7",
    "preprocessor_config.json": "9b36b57ebaf20f09bf4c22100ccc21877ea6bfe5aead0c00c59f8af8ccefacfc",
    "tokenizer_config.json": "14afe629fe4959b9e0d51e1852b8d9f7ad074f90a1a7125a4fcdd17f06e78fc8",
    "special_tokens_map.json": "baec30ea10906f16adb8c18af7a34023002c1746542612b8b41c9f09e1351351",
    "tokenizer.json": "cb9140fae3ac5122c972d37adf83e1248471a38147ad76f8215c8872c6fd8322",
    "model.safetensors": "612923381c76ec5a9bed335d1c48827e3f2e506ac31b044b63b2031fadee6a0b",
}
# 411 텍스트 입력 정책. 사전 원문은 그대로 두고 토크나이저 입력에만 소문자를 적용한다.
TEXT_POLICY = {"lowercase": True, "max_length": 64, "padding": "max_length", "truncation": False,
               "add_bos_token": False, "add_eos_token": True, "padding_side": "right"}
# 텍스트 모델 런타임 lock. 411이 쓴 OWLv2 overlay와 같다. 결과의 `text_runtime_sha256`은 이 파일의 SHA다.
TEXT_RUNTIME_LOCK = common.ML / "detection" / "env-lock.json"
# tokenizers의 rayon 풀은 정하지 않으면 논리 코어 수(서버 192)만큼 스레드를 만든다. 그래서 불러오기 전에 끈다.
TOKENIZER_ENV = {"TOKENIZERS_PARALLELISM": "false", "RAYON_NUM_THREADS": "1"}


def runtime_versions() -> dict:
    """텍스트 점수 계산에 쓰는 배포의 실제 버전. 서버 overlay는 PYTHONPATH로 얹으므로 모듈의 `__version__`을 읽는다."""
    return {m: _version(m) for m in ("transformers", "tokenizers", "torch")}


def check_runtime(lock: dict, versions: dict) -> None:
    """transformers·tokenizers는 lock `packages`, torch는 lock `base.packages`와 같아야 한다. 아니면 코드 2."""
    want = {"transformers": lock["packages"]["transformers"]["version"],
            "tokenizers": lock["packages"]["tokenizers"]["version"], "torch": lock["base"]["packages"]["torch"]}
    diff = {m: (versions.get(m), v) for m, v in want.items() if versions.get(m) != v}
    if diff:
        raise GuardError(INPUT_REJECTED, f"텍스트 런타임이 overlay lock과 다르다(실제, lock): {diff}")


class SiglipScorer:
    """SigLIP2 텍스트 점수기. 사전 텍스트 특징을 한 번 계산한다.

    `prepare`는 크롭 하나를 픽셀 배열로 바꾸며 전처리 스레드에서 돈다. 호출은 픽셀 묶음의 (크롭 수, 텍스트 수) 점수를 돌려준다.
    점수는 411과 같이 L2 정규화 특징의 내적 × exp(logit_scale) + logit_bias다. 결합은 순위만 쓴다.
    """

    def __init__(self, model_dir: Path, texts: list[str], device: str, threads: int):
        os.environ.update(TOKENIZER_ENV)
        import torch
        from transformers import GemmaTokenizerFast, SiglipImageProcessor, SiglipModel

        check_runtime(json.loads(TEXT_RUNTIME_LOCK.read_text(encoding="utf-8")), runtime_versions())
        torch.set_num_threads(threads)
        self.torch, self.device = torch, device
        self.processor = SiglipImageProcessor.from_pretrained(model_dir, local_files_only=True)
        tokenizer = GemmaTokenizerFast.from_pretrained(model_dir, local_files_only=True, add_bos_token=False,
                                                       add_eos_token=True, padding_side="right")
        model, info = SiglipModel.from_pretrained(model_dir, local_files_only=True, use_safetensors=True,
                                                  output_loading_info=True)
        if any(info.values()):
            raise GuardError(INPUT_REJECTED, f"SigLIP2 가중치를 엄격하게 읽지 못했다: {info}")
        self.model = model.to(device).eval()
        feats = []
        with torch.inference_mode():
            for i in range(0, len(texts), 64):
                tok = tokenizer([t.lower() for t in texts[i:i + 64]], padding="max_length", max_length=64,
                                truncation=False, return_tensors="pt")
                if tok["input_ids"].shape[1] != 64:
                    raise GuardError(INPUT_REJECTED, "텍스트가 64토큰을 넘는다")
                feats.append(self.model.get_text_features(**{k: v.to(device) for k, v in tok.items()
                                                             if k in ("input_ids", "attention_mask")}).float())
            self.text = torch.nn.functional.normalize(torch.cat(feats), dim=-1)
            self.scale, self.bias = self.model.logit_scale.exp().float(), self.model.logit_bias.float()
        self.runtime = {**runtime_versions(),
                        "device_name": torch.cuda.get_device_name(device) if str(device).startswith("cuda") else str(device)}

    def prepare(self, crop: Image.Image) -> np.ndarray:
        return self.processor(images=[crop], return_tensors="np")["pixel_values"]

    def __call__(self, pixels: np.ndarray) -> np.ndarray:
        torch = self.torch
        with torch.inference_mode():
            x = torch.from_numpy(pixels).to(self.device)
            image = torch.nn.functional.normalize(self.model.get_image_features(pixel_values=x).float(), dim=-1)
            return (image @ self.text.T * self.scale + self.bias).cpu().numpy().astype(np.float64)


def siglip_scorer(model_dir: Path, texts: list[str], device: str, threads: int) -> SiglipScorer:
    return SiglipScorer(model_dir, texts, device, threads)


def adoption(cls5: int, fused5: int, n: int, max_drop_permille: int) -> dict:
    """채택 판정. 정수로 비교한다(1%p = 10천분율)."""
    if n <= 0:
        raise GuardError(INPUT_REJECTED, "채택 판정의 분모가 0이다")
    drop = cls5 - fused5
    return {"classifier_top5": cls5, "fused_top5": fused5, "n": n, "drop": drop, "max_drop_permille": max_drop_permille,
            "drop_permille": round(drop * 1000 / n, 3), "adopted": drop * 1000 <= max_drop_permille * n}


class Counter:
    """행별 결합 결과에서 지표를 센다."""

    KEYS = ("classifier_top1", "classifier_top5", "text_top1", "text_top5", "fused_top1", "fused_top5",
            "slot_replaced", "slot_extension", "gain", "loss")

    def __init__(self):
        self.c = dict.fromkeys(self.KEYS, 0)
        self.n = 0

    def add(self, truth: str, r: dict) -> None:
        cls, text, fused = r["classifier_top5"], r["text_top5"], r["fused_top5"]
        if fused[0] != cls[0]:
            raise GuardError(INPUT_REJECTED, "결합 1위가 분류기 1위와 다르다")
        replaced = fused[-1] != cls[-1]
        self.n += 1
        for name, top in (("classifier", cls), ("text", text), ("fused", fused)):
            self.c[f"{name}_top1"] += truth == top[0]
            self.c[f"{name}_top5"] += truth in top
        self.c["slot_replaced"] += replaced
        self.c["slot_extension"] += replaced and fused[-1].startswith(dictionary_mod.LOCAL_PREFIX)
        self.c["gain"] += replaced and truth == fused[-1]
        self.c["loss"] += replaced and truth == cls[-1]

    def metrics(self) -> dict:
        c = self.c
        if c["fused_top5"] != c["classifier_top5"] - c["loss"] + c["gain"]:
            raise GuardError(INPUT_REJECTED, "결합 Top5 수가 분류기 Top5 − 잃은 것 + 얻은 것과 다르다")
        return {k: {"correct": v, "n": self.n} for k, v in c.items()}


def evaluate(rows: list[dict], codes: list[str], dictionary: dict, w10: dict, crop: Callable[[dict], Image.Image],
             tensor: Callable[[Image.Image], np.ndarray], class_logits: Callable[[np.ndarray], np.ndarray],
             text_scorer, batch_size: int = 32, workers: int = 8) -> tuple[dict, list[dict]]:
    """정답 크롭마다 두 모델 점수를 내고 `fusion.fuse_regions`로 결합한다. 지표와 행별 Top5를 돌려준다.

    `text_scorer.prepare(크롭)`은 텍스트 모델 픽셀 배열을 만들고 전처리 스레드에서 돈다. `text_scorer(픽셀 묶음)`이 점수를 낸다.
    """
    ids = {e["id"] for e in dictionary["entries"]}
    missing = sorted({r["code"] for r in rows} - ids)
    if missing:
        raise GuardError(INPUT_REJECTED, f"사전에 없는 val 코드: {missing[:5]}")
    counter, out = Counter(), []

    def prep(r: dict) -> tuple[np.ndarray, np.ndarray]:
        im = crop(r)
        return tensor(im), text_scorer.prepare(im)

    with ThreadPoolExecutor(workers) as ex:
        for i in range(0, len(rows), batch_size):
            batch = rows[i:i + batch_size]
            done = list(ex.map(prep, batch))
            logits = np.asarray(class_logits(np.concatenate([t for t, _ in done], axis=0)), dtype=np.float64)
            texts = np.asarray(text_scorer(np.concatenate([p for _, p in done], axis=0)), dtype=np.float64)
            if logits.shape != (len(batch), len(codes)) or texts.shape != (len(batch), len(dictionary["entries"])):
                raise GuardError(INPUT_REJECTED, f"점수 모양이 다르다: 분류기 {logits.shape}, 텍스트 {texts.shape}")
            region_ids = [f"{r['source']}:{r['stem']}" for r in batch]
            fused = fusion.fuse_regions(
                {"codes": codes, "regions": [{"id": k, "scores": s.tolist()} for k, s in zip(region_ids, logits)]},
                {"regions": [{"id": k, "scores": s.tolist()} for k, s in zip(region_ids, texts)]}, dictionary, w10)
            for r, f in zip(batch, fused):
                counter.add(r["code"], f)
                out.append({"id": f["id"], "code": r["code"], **{k: f[k] for k in
                            ("classifier_top5", "text_top5", "fused_top5", "text_slot")}})
    return counter.metrics(), out


def env_threads(env: dict) -> int:
    """수치 라이브러리 스레드 환경 변수(`common.THREAD_ENV`) 네 개가 모두 양의 정수여야 한다. 그중 최댓값을 돌려준다.

    정하지 않고 기동하면 numpy·OpenBLAS가 코어 수만큼 풀을 만든다(`ml/training/README.md` 공유 서버 CPU 상한).
    """
    values = {k: env.get(k) for k in common.THREAD_ENV}
    if not all(v is not None and v.isdigit() and int(v) >= 1 for v in values.values()):
        raise GuardError(INPUT_REJECTED, f"수치 라이브러리 스레드 환경 변수를 모두 1 이상 정수로 정해야 한다: {values}")
    return max(int(v) for v in values.values())


def check_cpu(workers: int, ort_threads: int, torch_threads: int, budget: int, numeric_threads: int = 0) -> None:
    """전처리 + onnxruntime + torch + 수치 라이브러리 스레드 합계가 예산 이하인지 434 검사로 본다.

    예산은 `common.CPU_BUDGET`(48)을 넘을 수 없다. tokenizers 풀은 `TOKENIZER_ENV`로 1개로 묶는다.
    """
    if torch_threads < 1:
        raise GuardError(INPUT_REJECTED, "--torch-threads는 1 이상이다")
    eval_v2val.check_cpu(workers, ort_threads + torch_threads + numeric_threads, budget)


def crop_region(raw: Image.Image, box, preprocess) -> Image.Image:
    """434 `Preprocess(raw, box)`와 같은 영역을 PIL 크롭으로 돌려준다. EXIF 보정 → RGB → 여백을 더한 상자로 크롭."""
    im = (ImageOps.exif_transpose(raw) if preprocess.exif_transpose else raw).convert("RGB")
    return im.crop(preprocess.crop_box(box, im.size)) if box is not None else im


def check_reference(ref: dict, inputs: dict) -> None:
    """434 INT8 평가 결과와 모델·labels·크롭 원천 SHA, 정밀도가 같아야 한다. 아니면 코드 4(같은 후보·같은 입력 보장)."""
    want = {"precision": "INT8", "labels_csv": inputs["labels_csv"], "crop_source": inputs["crop_source"],
            "model": inputs["model"]}
    got = {"precision": ref.get("precision"), **{k: (ref.get("inputs") or {}).get(k) for k in want if k != "precision"}}
    diff = sorted(k for k in want if got[k] != want[k])
    if diff:
        raise GuardError(INPUT_PIN_MISMATCH, f"434 기준 결과와 입력이 다르다: {diff}")


def reference_compare(ref: dict, metrics: dict) -> dict:
    """분류기 정답 크롭 Top1·Top5를 434 결과의 `gt_top1`·`gt_top5`와 나란히 둔다. 판정에는 쓰지 않고 남기기만 한다."""
    pairs = {"top1": (metrics["classifier_top1"], ref["metrics"]["gt_top1"]),
             "top5": (metrics["classifier_top5"], ref["metrics"]["gt_top5"])}
    out = {k: {"s6": a, "434": b} for k, (a, b) in pairs.items()}
    out["same"] = all(a == b for a, b in pairs.values())
    return out


def _version(module: str) -> str | None:
    """서버 OWLv2 환경은 overlay 폴더를 PYTHONPATH로 얹으므로 배포 메타데이터 대신 모듈의 버전을 읽는다."""
    try:
        return importlib.import_module(module).__version__
    except ImportError:
        return None


def run(args: argparse.Namespace, outputs: list[str], paths: list, compute: Callable[[dict], tuple[dict, list]]) -> dict:
    """`training.w09a.common.run`과 같은 틀이다. 그 함수는 원장 행의 Jira를 434로 적으므로 560 기록을 여기서 따로 쓴다.

    규칙 SHA를 대조한 뒤 계산하고, 결과·행별 출력과 원장 행을 함께 쓴다. 거부하면 아무것도 쓰지 않는다.
    """
    reject_sealed(args.ledger, args.rules, *outputs, *[p for p in paths if p is not None])
    for p in outputs:
        if Path(p).exists():
            raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {p}")
    ledger = Ledger(args.ledger)
    started = now()
    info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
    doc, extra = compute(info["rules"])
    commit, dirty = common.code_state()
    doc = {"stage": STAGE, "rules_sha256": info["rules_sha"], "rules_commit": info["rules_commit"], "code_commit": commit,
           "code_dirty": dirty, "outputs": {Path(p).name: sha256_bytes(data) for p, data in extra},
           "runtime": common.runtime(), **doc}
    data = common.canonical(doc)
    row = {"run_id": args.run_id, "jira": JIRA, "stage": STAGE, "started_at": started, "ended_at": now(),
           "rules_sha": info["rules_sha"], "rules_commit": info["rules_commit"], "code_commit": commit,
           "inputs": doc["inputs"], "output_path": str(outputs[0]), "output_sha": sha256_bytes(data), "exit_code": 0,
           "note": "ml/training·ml/guard·ml/evaluation에 커밋되지 않은 변경 있음" if dirty else None}
    write_outputs([(Path(outputs[0]), data), *extra], ledger, {k: v for k, v in row.items() if v is not None})
    return doc


def main(argv: list[str] | None = None) -> dict:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0], allow_abbrev=False)
    parser.add_argument("--dataset", required=True)
    parser.add_argument("--labels-sha", required=True)
    parser.add_argument("--image-root", required=True)
    parser.add_argument("--crop-source", required=True)
    parser.add_argument("--crop-source-sha", required=True)
    parser.add_argument("--model-dir", required=True, help="후보 INT8 폴더(model.onnx·classes.json·preprocess.json)")
    parser.add_argument("--pin", action="append", default=[], help="모델 폴더 파일=SHA256. 세 파일 모두")
    parser.add_argument("--reference", required=True, help="같은 후보의 434 INT8 평가 결과(eval_v2val 출력)")
    parser.add_argument("--reference-sha", required=True)
    parser.add_argument("--text-model-dir", required=True, help="SigLIP2 폴더. 파일 SHA는 코드에 고정했다")
    parser.add_argument("--dictionary", default=str(dictionary_mod.DEFAULT_DICTIONARY))
    parser.add_argument("--device", default="cuda")
    parser.add_argument("--batch-size", type=int, default=32)
    parser.add_argument("--workers", type=int, default=8, help="전처리 스레드 수(텍스트 모델 픽셀 변환 포함)")
    parser.add_argument("--ort-threads", type=int, default=8, help="onnxruntime 연산 스레드 수")
    parser.add_argument("--torch-threads", type=int, default=4, help="텍스트 모델 torch CPU 스레드 수")
    parser.add_argument("--cpu-budget", type=int, default=common.CPU_BUDGET)
    parser.add_argument("--out", required=True)
    parser.add_argument("--rows-out", required=True, help="행별 Top5 JSONL")
    common.add_common_args(parser)
    args = parser.parse_args(argv)
    pins = dict(p.split("=", 1) for p in args.pin)
    if sorted(pins) != sorted(eval_v2val.MODEL_FILES):
        raise GuardError(INPUT_REJECTED, f"모델 핀은 {eval_v2val.MODEL_FILES} 세 파일이어야 한다: {sorted(pins)}")
    numeric_threads = env_threads(os.environ)  # 계산 전에 거부한다
    check_cpu(args.workers, args.ort_threads, args.torch_threads, args.cpu_budget, numeric_threads)
    model_dir, text_dir, dataset = Path(args.model_dir), Path(args.text_model_dir), Path(args.dataset)

    def compute(rules: dict):
        from evaluation.classifier_runtime import Preprocess

        w10 = fusion.rule_of(rules)
        adopt_rule = w10["adoption"]
        if adopt_rule.get("crop") != "gt_crop" or adopt_rule.get("metric") != "top5" or adopt_rule.get("split") != "v2_val":
            raise GuardError(INPUT_REJECTED, f"이 도구는 v2 val 정답 크롭 Top5 채택만 잰다: {adopt_rule}")
        inputs = {"labels_csv": common.pin(dataset / "labels.csv", args.labels_sha, "변환기 labels.csv"),
                  "crop_source": common.pin(args.crop_source, args.crop_source_sha, "크롭 원천"),
                  "dictionary": common.pin(args.dictionary, w10["dictionary"]["sha256"], "텍스트 사전 v2"),
                  "model": {f: common.pin(model_dir / f, pins[f], f) for f in eval_v2val.MODEL_FILES},
                  "reference": common.pin(args.reference, args.reference_sha, "434 INT8 평가 결과"),
                  "text_model": {f: common.pin(text_dir / f, s, f) for f, s in TEXT_MODEL_PINS.items()},
                  "text_runtime_lock": common.pin(TEXT_RUNTIME_LOCK, None, "텍스트 런타임 lock"),
                  "tool": common.pin(__file__, None, "S6 도구")}
        reference = json.loads(Path(args.reference).read_text(encoding="utf-8"))
        check_reference(reference, inputs)
        eval_v2val.check_precision(model_dir / "model.onnx", adopt_rule["precision"])
        dictionary = dictionary_mod.load(args.dictionary)
        rows = eval_v2val.val_rows(dataset, Path(args.crop_source))
        classes = sorted(json.loads((model_dir / "classes.json").read_text(encoding="utf-8")), key=lambda c: c["index"])
        codes = [c["code"] for c in classes]
        preprocess = Preprocess.from_json(json.loads((model_dir / "preprocess.json").read_text(encoding="utf-8")))
        opener = eval_v2val.Opener(Path(args.image_root), {r["work_path"] for r in rows})

        def crop(r: dict) -> Image.Image:
            with opener(r["work_path"]) as raw:
                return crop_region(raw, r["gt_box"], preprocess)

        texts = [e["text"] for e in dictionary["entries"]]
        scorer = TEXT_SCORER(text_dir, texts, args.device, args.torch_threads)
        metrics, out = evaluate(rows, codes, dictionary, w10, crop, lambda im: preprocess(im, None),
                                eval_v2val.onnx_logits(model_dir / "model.onnx", args.ort_threads), scorer,
                                args.batch_size, args.workers)
        opened = sorted(opener.opened)
        inputs.update(fusion.model_identity({"model_sha256": inputs["model"]["model.onnx"]},
                                            {"model_id": TEXT_MODEL_ID, "runtime_sha256": inputs["text_runtime_lock"]}))
        rows_data = "".join(json.dumps(r, ensure_ascii=False) + "\n" for r in out).encode("utf-8")
        doc = {"jira": JIRA, "inputs": inputs, "rule": w10["rule"], "text_policy": TEXT_POLICY,
               "text_runtime": {**getattr(scorer, "runtime", runtime_versions()), "device": args.device,
                                "env": {k: os.environ.get(k) for k in TOKENIZER_ENV}},
               "cpu": {"workers": args.workers, "ort_threads": args.ort_threads, "torch_threads": args.torch_threads,
                       "numeric_threads": numeric_threads, "budget": args.cpu_budget},
               "metrics": metrics, "reference_434": reference_compare(reference, metrics),
               "adoption": adoption(metrics["classifier_top5"]["correct"], metrics["fused_top5"]["correct"],
                                    metrics["fused_top5"]["n"], adopt_rule["max_drop_permille"]),
               "photos_opened": len(opened),
               "photos_opened_sha256": hashlib.sha256("\n".join(opened).encode("utf-8")).hexdigest()}
        return doc, [(Path(args.rows_out), rows_data)]

    doc = run(args, [args.out, args.rows_out],
              [args.dataset, args.image_root, args.crop_source, args.model_dir, args.reference, args.text_model_dir,
               args.dictionary], compute)
    print(json.dumps({"adoption": doc["adoption"], "reference_434": doc["reference_434"]}, ensure_ascii=False))
    return doc


# 테스트는 transformers 없이 돌도록 이 이름을 가짜 점수기로 바꾼다.
TEXT_SCORER = siglip_scorer


if __name__ == "__main__":
    sys.exit(common.cli(main))
