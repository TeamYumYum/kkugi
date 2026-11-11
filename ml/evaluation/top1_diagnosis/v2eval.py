"""분할 v2 동결 manifest에서 평가 행을 고르고 분류기 로그 확률을 낸다(S15P31E101-433 플랜 8.1, 427 T28).

입력은 SHA 사슬로 대조한다. 동결 기록은 호출자가 넘긴 기대 SHA, manifest는 동결 기록의 `manifest_sha256`,
`labels.csv`는 동결 기록의 `inputs.labels_csv`와 같아야 한다. 다르면 코드 4다.

고르지 않은 평가 묶음(P3이면 게이트 절반, 게이트 평가면 진단 절반, P4면 test 전체)의 사진은 막힌 경로로 두고 열지 않는다. 여는 함수가
막힌 경로를 받으면 코드 2로 멈추고, 출력에는 열어 본 막힌 사진 수 0을 적는다.
"""

from __future__ import annotations

import csv
import json
from collections.abc import Callable
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from PIL import Image

from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError
from guard.paths import reject_sealed

from .s411 import sha256_file

HALVES = ("diagnosis", "gate")  # 깨끗한 공통 test의 두 절반(427 플랜 2.3)
PARTS = (*HALVES, "val")
MODEL_FILES = ("classes.json", "model.onnx", "preprocess.json")


def _pin(path: Path, expected: str, what: str) -> None:
    reject_sealed(path)
    if not path.is_file():
        raise GuardError(INPUT_REJECTED, f"{what} 파일이 없다: {path}")
    actual = sha256_file(path)
    if actual != expected:
        raise GuardError(INPUT_PIN_MISMATCH, f"{what} SHA {actual}가 기대값 {expected}와 다르다: {path}")


def _selected(bundle: dict, part: str) -> bool:
    if part in HALVES:
        return bundle.get("split") == "test" and bundle.get("eval_half") == part
    return bundle.get("split") == "val"


def load(freeze_path: str | Path, freeze_sha: str, manifest_path: str | Path, dataset_dir: str | Path, part: str) -> dict:
    """`part` 행과 막힌 경로를 돌려준다. 행에는 labels.csv의 상자를 붙인다."""
    if part not in PARTS:
        raise GuardError(INPUT_REJECTED, f"평가 부분은 {PARTS} 중 하나다: {part}")
    freeze_path, manifest_path, dataset = Path(freeze_path), Path(manifest_path), Path(dataset_dir)
    _pin(freeze_path, freeze_sha, "동결 기록")
    record = json.loads(freeze_path.read_text(encoding="utf-8"))
    _pin(manifest_path, record["manifest_sha256"], "manifest")
    _pin(dataset / "labels.csv", record["inputs"]["labels_csv"], "labels.csv")
    bundles = json.loads(manifest_path.read_text(encoding="utf-8"))["bundles"]

    rows, blocked = [], set()
    for b in bundles:
        if _selected(b, part):
            if part in HALVES and any(m["source"] != "aihub74" for m in b["members"]):
                raise GuardError(INPUT_REJECTED, f"{part} 절반에 74번이 아닌 사진이 있다: {b['bundle_id']}")
            rows += [{"bundle_id": b["bundle_id"], "source": m["source"], "stem": m["stem"], "code": m["code"],
                      "work_path": m["work_path"]} for m in b["members"]]
        elif b.get("split") == "test" or (part in HALVES and b.get("split") == "val"):
            blocked.update(m["work_path"] for m in b["members"])
    if not rows:
        raise GuardError(INPUT_REJECTED, f"평가 행이 없다: {part}")

    wanted = {(r["source"], r["stem"]): r for r in rows}
    prior: dict[str, int] = {}
    with open(dataset / "labels.csv", encoding="utf-8", newline="") as f:
        for lab in csv.DictReader(f):
            if lab["split"] == "train":
                prior[lab["code"]] = prior.get(lab["code"], 0) + 1
            r = wanted.get((lab["source"], lab["stem"]))
            if r is None:
                continue
            if lab["work_path"] != r["work_path"] or lab["code"] != r["code"]:
                raise GuardError(INPUT_PIN_MISMATCH, f"labels.csv 행이 manifest와 다르다: {lab['stem']}")
            r["box"] = box_from_label(lab)
    missing = [r["stem"] for r in rows if "box" not in r]
    if missing:
        raise GuardError(INPUT_REJECTED, f"labels.csv에 없는 평가 행이 있다: {missing[:3]}")
    return {"rows": rows, "blocked": blocked, "dataset": dataset, "train_counts": prior, "part": part,
            "inputs": {"freeze_record": freeze_sha, "manifest": record["manifest_sha256"],
                       "labels_csv": record["inputs"]["labels_csv"], "split_version": record.get("split_version")}}


def box_from_label(lab: dict) -> tuple[int, int, int, int] | None:
    """`eval_classifier.split`과 같다. 음식 상자, 없으면 dish 상자, 그것도 없으면 사진 전체."""
    for prefix in ("food", "dish"):
        vals = [lab.get(f"{prefix}_{k}", "") for k in ("xmin", "ymin", "xmax", "ymax")]
        if all(v != "" for v in vals):
            return tuple(int(v) for v in vals)  # type: ignore[return-value]
    return None


@dataclass
class Model:
    name: str
    precision: str
    codes: list[str]
    preprocess: Callable[[Image.Image, tuple | None], np.ndarray]
    logits: Callable[[np.ndarray], np.ndarray]


def load_model(name: str, precision: str, folder: str | Path, pins: dict[str, str], threads: int | None = None) -> Model:
    """모델 폴더의 세 파일(`MODEL_FILES`)을 핀과 대조하고 CPU onnxruntime 세션을 연다. `threads`는 연산 스레드 수다."""
    from evaluation.classifier_runtime import Classifier

    folder = Path(folder)
    missing = [f for f in MODEL_FILES if f not in pins]
    if missing:
        raise GuardError(INPUT_REJECTED, f"{name} 모델 핀에 {missing}가 없다. `Classifier`가 읽는 세 파일을 모두 고정한다")
    for file, expected in pins.items():
        _pin(folder / file, expected, f"{name} {file}")
    if threads is None:
        clf = Classifier(folder)
        return Model(name, precision, [c.code for c in clf.classes], clf.preprocess,
                     lambda x: clf.session.run(None, {clf.input_name: x})[0])
    return _limited_model(name, precision, folder, threads)


def _limited_model(name: str, precision: str, folder: Path, threads: int) -> Model:
    """`Classifier`와 같은 전처리·클래스 순서로 열되, onnxruntime 연산 스레드를 `threads`로 막는다(627, 서버 CPU 48 규칙).

    `classifier_runtime.py`는 해시로 고정된 평가 계약이라 고치지 않는다. 스레드를 정하지 않으면 물리 코어 수만큼 쓴다.
    """
    import onnxruntime as ort

    from evaluation.classifier_runtime import Preprocess

    raw = sorted(json.loads((folder / "classes.json").read_text(encoding="utf-8")), key=lambda c: c["index"])
    if [c["index"] for c in raw] != list(range(len(raw))):
        raise GuardError(INPUT_REJECTED, f"{name} classes.json의 index가 0부터 연속이 아니다")
    preprocess = Preprocess.from_json(json.loads((folder / "preprocess.json").read_text(encoding="utf-8")))
    opts = ort.SessionOptions()
    opts.intra_op_num_threads, opts.inter_op_num_threads = threads, 1
    session = ort.InferenceSession(str(folder / "model.onnx"), sess_options=opts, providers=["CPUExecutionProvider"])
    input_name = session.get_inputs()[0].name
    return Model(name, precision, [c["code"] for c in raw], preprocess, lambda x: session.run(None, {input_name: x})[0])


class Opener:
    """평가 사진만 연다. 막힌 경로를 받으면 멈춘다."""

    def __init__(self, dataset: Path, blocked: set[str]):
        self.dataset, self.blocked, self.opened = dataset, blocked, 0

    def __call__(self, work_path: str) -> Image.Image:
        if work_path in self.blocked:
            raise GuardError(INPUT_REJECTED, f"고르지 않은 평가 사진을 열려 했다: {work_path}")
        self.opened += 1
        return Image.open(self.dataset / work_path)


def log_probs(model: Model, rows: list[dict], opener: Opener, batch_size: int = 32, workers: int = 16) -> np.ndarray:
    """행 순서대로 log softmax(float32)를 낸다. 전처리는 스레드로 나눈다."""

    def prep(r: dict) -> np.ndarray:
        with opener(r["work_path"]) as im:
            return model.preprocess(im, r["box"])

    out = np.empty((len(rows), len(model.codes)), dtype=np.float32)
    with ThreadPoolExecutor(workers) as ex:
        for i in range(0, len(rows), batch_size):
            x = np.concatenate(list(ex.map(prep, rows[i:i + batch_size])), axis=0)
            z = np.asarray(model.logits(x), dtype=np.float64)
            z -= z.max(axis=1, keepdims=True)
            out[i:i + len(x)] = z - np.log(np.exp(z).sum(axis=1, keepdims=True))
    return out


def top1_codes(lp: np.ndarray, codes: list[str], allowed: list[str] | None = None) -> list[str]:
    """동점이면 낮은 색인이 이긴다(`np.argmax`). `allowed`가 있으면 그 코드 안에서 고른다."""
    if allowed is None:
        return [codes[i] for i in np.argmax(lp, axis=1)]
    idx = np.array([codes.index(c) for c in allowed])
    return [codes[idx[i]] for i in np.argmax(lp[:, idx], axis=1)]
