"""OWLv2 음식 탐지 실행기(S15P31E101-429 플랜 2.6·2.7·2.9).

411 탐지 캐시를 만든 `detect_dishes.py`와 같은 순서로 탐지한다. EXIF 정방향 → RGB → 질의 → 정사각형 패딩 기준
후처리 → NMS → 16픽셀 미만·면적 95% 초과 제거 → 정수 상자·점수 넷째 자리다. 실행 전에 `owlv2_env`의 검사를 모두
통과해야 하고, CUDA 초기화 전에 결정성 설정을 적용한 뒤 다시 읽어 확인한다. transformers와 torch는 함수 안에서 늦게
import하므로 후처리·기록·검사 함수는 transformers 없이 시험할 수 있다.

서버 사용(`ml/`에서, overlay를 PYTHONPATH 맨 앞에 두고 HF_HUB_OFFLINE=1, TRANSFORMERS_OFFLINE=1, CUDA_VISIBLE_DEVICES=0):
    python -m detection.owlv2_detect run --snapshot S --overlay O --inputs DIR --out OUT.json --record REC.json \\
        [--raw-dir RAW] [--threshold 0.15] [--queries Q1 Q2 ...] [--batch-size 1 [--measure-throughput]] \\
        [--repeat 1] [--device cuda:0]
    python -m detection.owlv2_detect compare --a OUT1.json --b OUT2.json --a-raw RAW1 --b-raw RAW2 --report R.json
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import subprocess
import sys
import time
from pathlib import Path, PurePath
from typing import Callable, Iterable

from detection import owlv2_env
from guard.exit_codes import INPUT_REJECTED, GuardError, run_cli
from guard.paths import reject_sealed
from guard.rules import sha256_file

HERE = Path(__file__).resolve().parent
IMAGE_SUFFIXES = (".jpg", ".jpeg", ".png", ".webp")
RECORD_SCHEMA = "owlv2-run-record-v1"
RAW_KEYS = ("logits", "pred_boxes")
CODE_FILES = ("owlv2_detect.py", "owlv2_env.py", "reproduce.py")


# ---- 결정성(플랜 2.7) ----

def read_determinism(torch, environ: dict) -> dict:
    return {
        "cublas_workspace_config": environ.get("CUBLAS_WORKSPACE_CONFIG"),
        "deterministic_algorithms": bool(torch.are_deterministic_algorithms_enabled()),
        "cudnn_benchmark": bool(torch.backends.cudnn.benchmark),
        "cudnn_deterministic": bool(torch.backends.cudnn.deterministic),
        "matmul_allow_tf32": bool(torch.backends.cuda.matmul.allow_tf32),
        "cudnn_allow_tf32": bool(torch.backends.cudnn.allow_tf32),
        "seed": int(torch.initial_seed()),
    }


def expected_determinism(lock: dict) -> dict:
    inf = lock["inference"]
    return {"cublas_workspace_config": inf["cublas_workspace_config"], "deterministic_algorithms": True,
            "cudnn_benchmark": False, "cudnn_deterministic": True, "matmul_allow_tf32": False,
            "cudnn_allow_tf32": False, "seed": inf["seed"]}


def configure_determinism(torch, environ: dict, lock: dict) -> dict:
    """CUDA 초기화 전에 결정성 설정을 적용하고 다시 읽어 대조한다. 하나라도 다르면 코드 2로 거부한다(T10)."""
    if torch.cuda.is_initialized():
        raise GuardError(INPUT_REJECTED, "CUDA가 이미 초기화돼 CUBLAS_WORKSPACE_CONFIG를 적용할 수 없다")
    inf = lock["inference"]
    environ["CUBLAS_WORKSPACE_CONFIG"] = inf["cublas_workspace_config"]
    torch.use_deterministic_algorithms(True)
    torch.backends.cudnn.benchmark = False
    torch.backends.cudnn.deterministic = True
    torch.backends.cuda.matmul.allow_tf32 = False
    torch.backends.cudnn.allow_tf32 = False
    torch.manual_seed(inf["seed"])
    applied = read_determinism(torch, environ)
    expected = expected_determinism(lock)
    if applied != expected:
        diff = {k: (applied[k], expected[k]) for k in expected if applied[k] != expected[k]}
        raise GuardError(INPUT_REJECTED, f"결정성 설정이 적용되지 않았다: {diff}")
    return applied


# ---- 입력과 후처리(플랜 2.6) ----

def load_image(path: str | os.PathLike):
    """EXIF 방향을 반영한 RGB 이미지와 정방향 크기 (w, h)를 돌려준다(T8)."""
    from PIL import Image, ImageOps

    with Image.open(path) as im:
        im = ImageOps.exif_transpose(im).convert("RGB")
    return im, im.size


def postprocess(boxes, scores, labels, size: tuple[int, int], det: dict, nms_fn: Callable) -> list[dict]:
    """프로세서 후처리 결과(정사각형 한 변 기준 좌표)를 411 캐시 형식의 상자 목록으로 바꾼다(T7).

    `nms_fn(boxes, scores, iou)`는 남길 색인을 점수 내림차순으로 돌려준다. 서버에서는 `torchvision.ops.nms`다.
    """
    w, h = size
    keep = nms_fn(boxes, scores, det["nms_iou"]) if len(boxes) else []
    dets = []
    for k in keep:
        k = int(k)
        x0, y0, x1, y1 = [float(v) for v in boxes[k]]
        x0, y0, x1, y1 = max(0, x0), max(0, y0), min(w, x1), min(h, y1)
        area = (x1 - x0) * (y1 - y0) / (w * h)
        if x1 - x0 < det["min_side"] or y1 - y0 < det["min_side"] or area > det["max_area"]:
            continue
        dets.append({"box": [round(x0), round(y0), round(x1), round(y1)],
                     "score": round(float(scores[k]), det["score_decimals"]),
                     "query": det["queries"][int(labels[k])], "area": round(area, det["area_decimals"])})
    return dets


def _posix(value):
    if isinstance(value, PurePath):
        return value.as_posix()
    if isinstance(value, dict):
        return {str(k): _posix(v) for k, v in value.items()}
    if isinstance(value, (list, tuple)):
        return [_posix(v) for v in value]
    if isinstance(value, str) and "\\" in value:
        return value.replace("\\", "/")
    return value


def canonical_bytes(doc) -> bytes:
    """정렬 키·POSIX 경로·UTF-8의 정규 JSON(T9). 두 실행의 출력 비교는 이 bytes의 SHA로 한다."""
    return (json.dumps(_posix(doc), ensure_ascii=False, sort_keys=True, separators=(",", ":"),
                       allow_nan=False) + "\n").encode("utf-8")


def list_inputs(inputs: str | os.PathLike) -> list[Path]:
    root = Path(inputs)
    if not root.is_dir():
        raise GuardError(INPUT_REJECTED, f"입력 폴더가 없다: {root}")
    files = sorted(p for p in root.iterdir() if p.suffix.lower() in IMAGE_SUFFIXES)
    if not files:
        raise GuardError(INPUT_REJECTED, f"입력 이미지가 없다: {root}")
    reject_sealed(*files)
    return files


def resolve_params(lock: dict, threshold: float | None, batch_size: int | None, queries: list[str] | None = None,
                   measure_throughput: bool = False) -> tuple[dict, int, dict, bool]:
    """lock 기본값에 인자를 덮어쓴 탐지 매개변수, 배치 크기, 바뀐 항목, 결정성 확인 여부를 돌려준다(T11).

    lock의 `batch_size_fixed`가 true면 다른 배치 크기는 `measure_throughput`일 때만 허용한다(리뷰 U4). 결정성 확인
    여부는 배치 크기가 고정됐고 그 값으로 실행할 때만 true다. 질의를 바꾸면 라벨 색인은 새 질의 순서를 따른다(U5).
    """
    det = dict(lock["detector"])
    inf = lock["inference"]
    batch = inf["batch_size"]
    overrides = {}
    if threshold is not None and threshold != det["threshold"]:
        if not 0 < threshold < 1:
            raise GuardError(INPUT_REJECTED, f"임계값은 0과 1 사이여야 한다: {threshold}")
        overrides["threshold"] = {"lock": det["threshold"], "used": threshold}
        det["threshold"] = threshold
    if queries is not None and list(queries) != det["queries"]:
        if not queries or not all(q.strip() for q in queries) or len(set(queries)) != len(queries):
            raise GuardError(INPUT_REJECTED, f"질의는 비어 있지 않고 서로 달라야 한다: {queries}")
        overrides["queries"] = {"lock": det["queries"], "used": list(queries)}
        det["queries"] = list(queries)
    if batch_size is not None and batch_size != batch:
        if batch_size < 1:
            raise GuardError(INPUT_REJECTED, f"배치 크기는 1 이상이어야 한다: {batch_size}")
        if inf["batch_size_fixed"] and not measure_throughput:
            raise GuardError(INPUT_REJECTED,
                             f"배치 크기는 lock에 {batch}로 고정됐다. 다른 값은 --measure-throughput으로만 쓴다")
        overrides["batch_size"] = {"lock": batch, "used": batch_size}
        batch = batch_size
    validated = bool(inf["batch_size_fixed"]) and batch == inf["batch_size"]
    return det, batch, overrides, validated


def detect_files(files: list[Path], run_batch: Callable, det: dict, batch_size: int, nms_fn: Callable,
                 clock: Callable[[], float] = time.perf_counter) -> tuple[dict, list[dict]]:
    """파일을 이름순으로 `batch_size`씩 탐지한다. `run_batch(images, names)`는 이미지마다 (boxes, scores, labels)를 돌려준다.

    배치마다 실제 장수, 디코딩 시간, 추론 시간, 디코딩·추론·후처리를 합친 벽시계 시간을 돌려준다(리뷰 U6).
    """
    result, batches = {}, []
    for start in range(0, len(files), batch_size):
        chunk = files[start:start + batch_size]
        t0 = clock()
        loaded = [load_image(p) for p in chunk]
        t1 = clock()
        outputs = run_batch([im for im, _ in loaded], [p.name for p in chunk])
        t2 = clock()
        for p, (_, size), (boxes, scores, labels) in zip(chunk, loaded, outputs):
            result[p.name] = {"size": list(size), "dets": postprocess(boxes, scores, labels, size, det, nms_fn)}
        t3 = clock()
        batches.append({"images": len(chunk), "decode_seconds": t1 - t0, "infer_seconds": t2 - t1,
                        "wall_seconds": t3 - t0})
    return result, batches


def timing_summary(batches: list[dict]) -> dict:
    """첫 배치를 뺀 배치들의 실제 장수로 장당 시간을 낸다. S3 예상은 `wall_seconds_per_image`로 계산한다."""
    warm = batches[1:]
    warm_images = sum(b["images"] for b in warm)

    def per_image(key):
        return sum(b[key] for b in warm) / warm_images if warm_images else None

    return {"batches": len(batches), "images": sum(b["images"] for b in batches),
            "first_batch_seconds": batches[0]["wall_seconds"] if batches else None,
            "warm_images": warm_images,
            "wall_seconds_per_image": per_image("wall_seconds"),
            "decode_seconds_per_image": per_image("decode_seconds"),
            "infer_seconds_per_image": per_image("infer_seconds"),
            "total_wall_seconds": sum(b["wall_seconds"] for b in batches)}


def code_identity(root: Path = HERE) -> dict:
    """실행에 쓴 detection 코드의 파일 SHA와 git 커밋(읽지 못하면 None)이다(리뷰 U11)."""
    files = {name: sha256_file(root / name) for name in CODE_FILES}
    try:
        commit = subprocess.run(["git", "-C", str(root), "rev-parse", "HEAD"], check=True, capture_output=True,
                                text=True).stdout.strip()
        dirty = bool(subprocess.run(["git", "-C", str(root), "status", "--porcelain", "--", "."], check=True,
                                    capture_output=True, text=True).stdout.strip())
    except (OSError, subprocess.CalledProcessError):
        commit, dirty = None, None
    return {"files": files, "git_commit": commit, "git_dirty": dirty}


def build_record(*, lock: dict, lock_path, lock_sha256: str, runner_sha256: str, code: dict, overlay,
                 inputs: dict[str, str], inputs_dir, output_sha256: str, device: str, batch_size: int, det: dict,
                 overrides: dict, determinism: dict | None, determinism_validated: bool, packages: dict,
                 timing: dict, repeat: int, repeat_identical: bool | None) -> dict:
    """실행 기록. 출력과 별도 파일이며 출력 SHA로 연결된다(T11)."""
    return {
        "schema": RECORD_SCHEMA,
        "jira": lock["jira"],
        "env_lock_path": PurePath(lock_path).as_posix(),
        "env_lock_sha256": lock_sha256,
        "runner_sha256": runner_sha256,
        "code": code,
        "overlay": PurePath(overlay).as_posix(),
        "model": {"id": lock["model"]["id"], "revision": lock["model"]["revision"]},
        "packages": packages,
        "device": device,
        "batch_size": batch_size,
        "batch_size_fixed": lock["inference"]["batch_size_fixed"],
        "determinism_validated": determinism_validated,
        "params": det,
        "overrides": overrides,
        "determinism": determinism,
        "inputs_dir": PurePath(inputs_dir).as_posix(),
        "inputs": inputs,
        "output_sha256": output_sha256,
        "timing": timing,
        "repeat": repeat,
        "repeat_identical": repeat_identical,
    }


def write_new(path: str | os.PathLike, data: bytes) -> None:
    with open(path, "xb") as f:
        f.write(data)


def check_output_paths(out, record, raw_dir) -> None:
    """출력·기록·raw 경로가 서로 다르고 아직 없는지 시작 단계에서 확인한다. 아니면 코드 2다(리뷰 U10)."""
    targets = [p for p in (out, record, raw_dir) if p is not None]
    resolved = [os.path.normcase(os.path.realpath(p)) for p in targets]
    if len(set(resolved)) != len(resolved):
        raise GuardError(INPUT_REJECTED, f"출력·기록·raw 경로는 서로 달라야 한다: {targets}")
    for target in targets:
        if os.path.lexists(target):
            raise GuardError(INPUT_REJECTED, f"출력은 새 경로여야 한다: {target}")


# ---- 모델(서버 전용) ----

def load_model(snapshot, device: str, torch, owl=None):
    """SHA를 대조한 로컬 snapshot에서 safetensors만 읽는다. 네트워크와 원격 코드를 쓰지 않는다(T5)."""
    if owl is None:
        import transformers as owl
    proc = owl.Owlv2Processor.from_pretrained(snapshot, local_files_only=True)
    model = owl.Owlv2ForObjectDetection.from_pretrained(snapshot, local_files_only=True, use_safetensors=True,
                                                        torch_dtype=torch.float32)
    return proc, model.to(device).eval()


def make_run_batch(proc, model, det: dict, device: str, torch, raw_dir: Path | None):
    import numpy as np

    def run_batch(images, names):
        sides = [max(im.size) for im in images]
        inputs = proc(text=[det["queries"]] * len(images), images=images, return_tensors="pt").to(device)
        with torch.no_grad():
            out = model(**inputs)
        if raw_dir is not None:
            for i, name in enumerate(names):
                with open(raw_dir / f"{name}.npz", "xb") as f:
                    np.savez(f, logits=out.logits[i].float().cpu().numpy(),
                             pred_boxes=out.pred_boxes[i].float().cpu().numpy())
        # OWLv2는 정사각형으로 패딩해 추론하므로 긴 변 기준 크기로 되돌린다
        target = torch.tensor([[s, s] for s in sides], device=device)
        rs = proc.post_process_object_detection(out, threshold=det["threshold"], target_sizes=target)
        return [(r["boxes"], r["scores"], r["labels"]) for r in rs]

    return run_batch


# ---- 명령 ----

def run(args, environ: dict = os.environ) -> dict:
    lock = owlv2_env.load_lock(args.lock)
    owlv2_env.check_requirements(lock, Path(args.requirements).read_text(encoding="utf-8"))
    owlv2_env.check_offline(lock, environ)
    owlv2_env.check_gpu(args.device, environ)
    reject_sealed(args.snapshot, args.overlay, args.inputs, args.out, args.record, args.raw_dir)
    check_output_paths(args.out, args.record, args.raw_dir)
    if args.repeat < 1:
        raise GuardError(INPUT_REJECTED, f"--repeat는 1 이상이어야 한다: {args.repeat}")
    files = list_inputs(args.inputs)
    det, batch_size, overrides, validated = resolve_params(lock, args.threshold, args.batch_size, args.queries,
                                                           args.measure_throughput)
    owlv2_env.verify_snapshot(args.snapshot, lock)
    packages = owlv2_env.check_packages(lock, args.overlay)

    import torch
    from torchvision.ops import nms

    determinism = configure_determinism(torch, environ, lock)
    raw_dir = Path(args.raw_dir) if args.raw_dir else None
    if raw_dir is not None:
        raw_dir.mkdir(parents=True, exist_ok=False)
    proc, model = load_model(args.snapshot, args.device, torch)
    result, batches = detect_files(files, make_run_batch(proc, model, det, args.device, torch, raw_dir), det,
                                   batch_size, nms)
    output = canonical_bytes(result)
    repeat_identical = None
    for _ in range(args.repeat - 1):
        again, more = detect_files(files, make_run_batch(proc, model, det, args.device, torch, None), det,
                                   batch_size, nms)
        batches += more
        repeat_identical = (repeat_identical is not False) and canonical_bytes(again) == output
    record = build_record(
        lock=lock, lock_path=os.path.realpath(args.lock), lock_sha256=sha256_file(args.lock),
        runner_sha256=sha256_file(__file__), code=code_identity(), overlay=os.path.realpath(args.overlay),
        inputs={p.name: sha256_file(p) for p in files}, inputs_dir=args.inputs,
        output_sha256=hashlib.sha256(output).hexdigest(), device=args.device, batch_size=batch_size, det=det,
        overrides=overrides, determinism=determinism, determinism_validated=validated, packages=packages,
        timing=timing_summary(batches), repeat=args.repeat, repeat_identical=repeat_identical)
    write_new(args.out, output)
    write_new(args.record, canonical_bytes(record))
    return record


def _compare_arrays(a, b) -> dict:
    """dtype·모양을 대조한 뒤 bytes로 비트 동일을 판정한다. 최대 차이와 NaN 개수는 기록용이다(리뷰 U1)."""
    import numpy as np

    same_layout = a.dtype == b.dtype and a.shape == b.shape
    out = {"bit_identical": bool(same_layout and a.tobytes() == b.tobytes()), "same_layout": bool(same_layout),
           "nan_a": int(np.isnan(a).sum()) if a.dtype.kind == "f" else 0,
           "nan_b": int(np.isnan(b).sum()) if b.dtype.kind == "f" else 0, "max_abs_diff": None,
           "diff_has_nan": False}
    if same_layout and a.size:
        diff = np.abs(a.astype(np.float64) - b.astype(np.float64))
        out["diff_has_nan"] = bool(np.isnan(diff).any())
        out["max_abs_diff"] = None if out["diff_has_nan"] else float(diff.max())
    return out


def compare(a_out, b_out, a_raw, b_raw) -> dict:
    """두 실행의 출력 SHA와 후처리 전 텐서를 비교한다(V3). 통과는 출력 SHA 같음과 모든 raw 텐서의 비트 동일이다.

    raw 폴더 두 개가 필수다. 출력의 사진 목록과 raw 파일 목록이 같고 비어 있지 않아야 하며, 아니면 코드 2다.
    """
    import numpy as np

    if not a_raw or not b_raw:
        raise GuardError(INPUT_REJECTED, "결정성 비교에는 raw 폴더 두 개가 모두 필요하다")
    a_sha, b_sha = sha256_file(a_out), sha256_file(b_out)
    photos = {}
    for label, out_path, raw in (("a", a_out, a_raw), ("b", b_out, b_raw)):
        names = sorted(json.loads(Path(out_path).read_text(encoding="utf-8")))
        raw_files = sorted(p.name for p in Path(raw).iterdir()) if Path(raw).is_dir() else []
        if not names or raw_files != [f"{n}.npz" for n in names]:
            raise GuardError(INPUT_REJECTED, f"{label}: 출력 사진 {len(names)}장과 raw 파일 {len(raw_files)}개가 맞지 않는다")
        photos[label] = names
    if photos["a"] != photos["b"]:
        raise GuardError(INPUT_REJECTED, "두 실행의 사진 목록이 다르다")
    tensors = {key: {"files": 0, "bit_identical": True, "max_abs_diff": 0.0, "diff_has_nan": False, "nan_a": 0,
                     "nan_b": 0, "mismatched": []} for key in RAW_KEYS}
    for name in photos["a"]:
        with np.load(Path(a_raw) / f"{name}.npz") as a, np.load(Path(b_raw) / f"{name}.npz") as b:
            for key in RAW_KEYS:
                if key not in a.files or key not in b.files:
                    raise GuardError(INPUT_REJECTED, f"{name}: raw에 {key}가 없다")
                one, acc = _compare_arrays(a[key], b[key]), tensors[key]
                acc["files"] += 1
                acc["nan_a"] += one["nan_a"]
                acc["nan_b"] += one["nan_b"]
                if not one["bit_identical"]:
                    acc["bit_identical"] = False
                    acc["mismatched"].append(name)
                if one["diff_has_nan"]:
                    acc["diff_has_nan"] = True
                elif one["max_abs_diff"] is not None:
                    acc["max_abs_diff"] = max(acc["max_abs_diff"], one["max_abs_diff"])
    output_identical = a_sha == b_sha
    return {"a_sha256": a_sha, "b_sha256": b_sha, "output_identical": output_identical, "photos": len(photos["a"]),
            "tensors": tensors,
            "deterministic": output_identical and all(t["bit_identical"] for t in tensors.values())}


def build_parser() -> argparse.ArgumentParser:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    r = sub.add_parser("run", help="입력 폴더의 이미지를 탐지하고 출력과 실행 기록을 새 파일로 쓴다")
    r.add_argument("--lock", default=owlv2_env.DEFAULT_LOCK)
    r.add_argument("--requirements", default=owlv2_env.DEFAULT_REQUIREMENTS)
    r.add_argument("--snapshot", required=True)
    r.add_argument("--overlay", required=True)
    r.add_argument("--inputs", required=True)
    r.add_argument("--out", required=True)
    r.add_argument("--record", required=True)
    r.add_argument("--raw-dir")
    r.add_argument("--device", default="cuda:0")
    r.add_argument("--threshold", type=float)
    r.add_argument("--queries", nargs="+", help="질의 목록. 라벨 색인은 이 순서를 따른다")
    r.add_argument("--batch-size", type=int)
    r.add_argument("--measure-throughput", action="store_true",
                   help="lock에 고정된 배치와 다른 배치로 처리량만 잰다. 기록의 determinism_validated는 false다")
    r.add_argument("--repeat", type=int, default=1, help="처리량 측정용 반복. 반복 결과가 첫 결과와 같은지도 기록한다")
    c = sub.add_parser("compare", help="두 실행의 출력과 raw 텐서를 비교한다")
    c.add_argument("--a", required=True)
    c.add_argument("--b", required=True)
    c.add_argument("--a-raw", required=True)
    c.add_argument("--b-raw", required=True)
    c.add_argument("--report", required=True)
    return ap


def main(argv: Iterable[str] | None = None) -> None:
    args = build_parser().parse_args(list(argv) if argv is not None else None)
    if args.cmd == "run":
        record = run(args)
        print(json.dumps({"output_sha256": record["output_sha256"], "timing": record["timing"]}, ensure_ascii=False))
    else:
        reject_sealed(args.a, args.b, args.a_raw, args.b_raw, args.report)
        check_output_paths(args.report, None, None)
        report = compare(args.a, args.b, args.a_raw, args.b_raw)
        write_new(args.report, canonical_bytes(report))
        print(json.dumps(report, ensure_ascii=False))


if __name__ == "__main__":
    sys.exit(run_cli(main))
