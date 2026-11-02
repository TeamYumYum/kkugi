"""OWLv2 실행 환경 검사(S15P31E101-429 플랜 2.2~2.4).

`env-lock.json`을 기준으로 요구사항 파일, 가중치 snapshot, overlay 패키지, 오프라인 변수, GPU 변수를 확인한다.
거부 코드는 `guard.exit_codes`를 쓴다. 스키마·인자·오프라인 변수 위반은 2, 핀 불일치는 4, GPU 변수는 7이다.
transformers를 import하지 않으므로 transformers가 없는 로컬에서도 돈다.

서버 사용(`ml/`에서, overlay를 PYTHONPATH 맨 앞에 둔 상태):
    python -m detection.owlv2_env check --snapshot <snapshot 폴더> --overlay <overlay 폴더>
"""

from __future__ import annotations

import argparse
import hashlib
import importlib.metadata
import importlib.util
import json
import os
import re
import sys
from pathlib import Path
from typing import Callable

from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError, run_cli
from guard.gpu_launch import check_cuda_env
from guard.rules import sha256_file

HERE = Path(__file__).resolve().parent
DEFAULT_LOCK = HERE / "env-lock.json"
DEFAULT_REQUIREMENTS = HERE / "requirements-owlv2.txt"
SCHEMA = "owlv2-env-lock-v1"
PYPI_INDEX = "https://pypi.org/simple"
REQUIRED_OFFLINE_ENV = {"HF_HUB_OFFLINE": "1", "TRANSFORMERS_OFFLINE": "1"}

LOCK_KEYS = {"schema", "jira", "python", "index_url", "base", "packages", "model", "detector", "inference",
             "offline_env", "advisories"}
PACKAGE_KEYS = {"module", "version", "wheel", "url", "sha256", "bytes", "license", "det_copy_record_sha256"}
MODEL_KEYS = {"id", "revision", "source", "license", "files"}
MODEL_FILE_KEYS = {"sha256", "bytes", "hf_lfs"}
DETECTOR_KEYS = {"queries", "threshold", "nms_iou", "min_side", "max_area", "score_decimals", "area_decimals"}
INFERENCE_KEYS = {"dtype", "batch_size", "batch_size_fixed", "seed", "cublas_workspace_config"}
HEX40 = re.compile(r"^[0-9a-f]{40}$")
HEX64 = re.compile(r"^[0-9a-f]{64}$")
REQ_LINE = re.compile(r"^(?P<name>[A-Za-z0-9._-]+)==(?P<version>\S+)(?P<rest>(?:\s+--hash=sha256:[0-9a-f]{64})+)$")


def _keys(where: str, doc, required: set[str], optional: frozenset[str] = frozenset()) -> None:
    if not isinstance(doc, dict):
        raise GuardError(INPUT_REJECTED, f"{where}는 객체여야 한다")
    missing = required - doc.keys()
    unknown = doc.keys() - required - optional
    if missing or unknown:
        raise GuardError(INPUT_REJECTED, f"{where} 스키마 위반: 빠짐 {sorted(missing)}, 모름 {sorted(unknown)}")


def validate_lock(lock: dict) -> dict:
    _keys("env-lock", lock, LOCK_KEYS)
    if lock["schema"] != SCHEMA:
        raise GuardError(INPUT_REJECTED, f"env-lock schema가 {SCHEMA}가 아니다: {lock['schema']!r}")
    if not lock["packages"]:
        raise GuardError(INPUT_REJECTED, "env-lock packages가 비어 있다")
    for name, pkg in lock["packages"].items():
        _keys(f"packages.{name}", pkg, PACKAGE_KEYS)
        if not HEX64.match(pkg["sha256"]):
            raise GuardError(INPUT_REJECTED, f"packages.{name}.sha256 형식 위반")
    model = lock["model"]
    _keys("model", model, MODEL_KEYS)
    if not HEX40.match(model["revision"]):
        raise GuardError(INPUT_REJECTED, "model.revision은 40자 16진수 커밋이어야 한다")
    if not model["files"]:
        raise GuardError(INPUT_REJECTED, "model.files가 비어 있다")
    for name, f in model["files"].items():
        _keys(f"model.files.{name}", f, MODEL_FILE_KEYS, frozenset({"hf_blob_id"}))
        if not HEX64.match(f["sha256"]):
            raise GuardError(INPUT_REJECTED, f"model.files.{name}.sha256 형식 위반")
        if not f["hf_lfs"] and not HEX40.match(f.get("hf_blob_id", "")):
            raise GuardError(INPUT_REJECTED, f"model.files.{name}: LFS가 아닌 파일은 hf_blob_id가 필요하다")
    _keys("detector", lock["detector"], DETECTOR_KEYS)
    queries = lock["detector"]["queries"]
    if not queries or not all(isinstance(q, str) and q.strip() for q in queries):
        raise GuardError(INPUT_REJECTED, "detector.queries는 빈 문자열이 없는 목록이어야 한다")
    _keys("inference", lock["inference"], INFERENCE_KEYS)
    inf = lock["inference"]
    if not isinstance(inf["batch_size"], int) or isinstance(inf["batch_size"], bool) or inf["batch_size"] < 1:
        raise GuardError(INPUT_REJECTED, "inference.batch_size는 1 이상의 정수여야 한다")
    if not isinstance(inf["batch_size_fixed"], bool):
        raise GuardError(INPUT_REJECTED, "inference.batch_size_fixed는 true나 false여야 한다")
    if inf["dtype"] != "float32":
        raise GuardError(INPUT_REJECTED, f"inference.dtype은 float32만 쓴다: {inf['dtype']!r}")
    # 오프라인 강제와 인덱스는 lock을 바꿔도 풀리지 않도록 고정 값으로 검사한다(리뷰 U9).
    if lock["offline_env"] != REQUIRED_OFFLINE_ENV:
        raise GuardError(INPUT_REJECTED, f"offline_env는 {REQUIRED_OFFLINE_ENV}여야 한다: {lock['offline_env']}")
    if lock["index_url"] != PYPI_INDEX:
        raise GuardError(INPUT_REJECTED, f"index_url은 {PYPI_INDEX}여야 한다: {lock['index_url']}")
    return lock


def load_lock(path: str | os.PathLike = DEFAULT_LOCK) -> dict:
    try:
        doc = json.loads(Path(path).read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        raise GuardError(INPUT_REJECTED, f"env-lock을 읽을 수 없다: {e}") from e
    return validate_lock(doc)


def parse_requirements(text: str) -> tuple[list[str], dict[str, tuple[str, list[str]]]]:
    """요구사항 파일에서 인덱스 지정 줄과 `{배포: (버전, [sha256...])}`를 읽는다. 해시 없는 핀은 코드 2다."""
    index_lines, pins = [], {}
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("-"):
            index_lines.append(line)
            continue
        m = REQ_LINE.match(line)
        if not m:
            raise GuardError(INPUT_REJECTED, f"`==` 버전과 --hash=sha256 가 없는 줄: {line}")
        hashes = re.findall(r"--hash=sha256:([0-9a-f]{64})", m["rest"])
        pins[m["name"].lower()] = (m["version"], hashes)
    return index_lines, pins


def check_requirements(lock: dict, text: str) -> None:
    """요구사항 파일이 lock과 같은 배포·버전·해시이고 인덱스가 lock의 PyPI 하나인지 본다(T1)."""
    index_lines, pins = parse_requirements(text)
    if index_lines != [f"--index-url {lock['index_url']}"]:
        raise GuardError(INPUT_REJECTED, f"인덱스 지정은 `--index-url {lock['index_url']}` 한 줄이어야 한다: {index_lines}")
    want = {name: (pkg["version"], [pkg["sha256"]]) for name, pkg in lock["packages"].items()}
    if pins != want:
        raise GuardError(INPUT_PIN_MISMATCH, f"요구사항 파일과 env-lock이 다르다: {pins} != {want}")


def git_blob_sha1(path: Path) -> str:
    """Hugging Face 저장소가 LFS가 아닌 파일에 쓰는 git blob ID."""
    data = path.read_bytes()
    return hashlib.sha1(b"blob %d\0" % len(data) + data).hexdigest()


def verify_snapshot(snapshot: str | os.PathLike, lock: dict) -> dict:
    """snapshot 폴더의 파일 집합·크기·SHA256·blob ID가 lock과 정확히 같은지 본다. 다르면 코드 4다(T3)."""
    root = Path(snapshot)
    if not root.is_dir():
        raise GuardError(INPUT_REJECTED, f"snapshot 폴더가 없다: {root}")
    want = lock["model"]["files"]
    have = {p.name for p in root.iterdir()}
    if have != set(want):
        raise GuardError(INPUT_PIN_MISMATCH,
                         f"snapshot 파일 집합이 다르다: 빠짐 {sorted(set(want) - have)}, 더 있음 {sorted(have - set(want))}")
    checked = {}
    for name, f in sorted(want.items()):
        path = root / name
        size = path.stat().st_size
        digest = sha256_file(path)
        if size != f["bytes"] or digest != f["sha256"]:
            raise GuardError(INPUT_PIN_MISMATCH, f"{name}: bytes {size}·sha256 {digest}가 lock과 다르다")
        if not f["hf_lfs"] and git_blob_sha1(path) != f["hf_blob_id"]:
            raise GuardError(INPUT_PIN_MISMATCH, f"{name}: Hugging Face blob ID가 lock과 다르다")
        checked[name] = digest
    return checked


def _inside(path: str | os.PathLike, root: Path) -> bool:
    try:
        Path(os.path.realpath(path)).relative_to(Path(os.path.realpath(root)))
        return True
    except ValueError:
        return False


def installed_distributions(names: dict[str, str]) -> dict[str, dict]:
    """실제 환경에서 `{배포: {version, metadata, module}}`를 모은다. `names`는 배포 이름에서 모듈 이름으로의 대응이다."""
    found = {}
    for dist_name, module in names.items():
        try:
            dist = importlib.metadata.distribution(dist_name)
        except importlib.metadata.PackageNotFoundError:
            found[dist_name] = None
            continue
        spec = importlib.util.find_spec(module)
        found[dist_name] = {"version": dist.version, "metadata": str(dist.locate_file("")),
                            "module": spec.origin if spec else None}
    return found


def check_packages(lock: dict, overlay: str | os.PathLike,
                   collect: Callable[[dict[str, str]], dict[str, dict]] | None = None,
                   base_collect: Callable[[dict[str, str]], dict[str, dict]] | None = None) -> dict:
    """lock 배포가 overlay에서 정확한 버전으로 import되고, 기반 패키지 버전이 lock과 같은지 본다. 다르면 코드 4다(T4).

    수집 함수를 주지 않으면 호출 시점의 `installed_distributions`를 쓴다.
    """
    collect = collect or installed_distributions
    base_collect = base_collect or installed_distributions
    if not Path(overlay).is_dir():
        raise GuardError(INPUT_REJECTED, f"overlay 폴더가 없다: {overlay}")
    names = {name: pkg["module"] for name, pkg in lock["packages"].items()}
    found = collect(names)
    problems = []
    for name, pkg in sorted(lock["packages"].items()):
        info = found.get(name)
        if info is None:
            problems.append(f"{name}: 설치되지 않음")
        elif info["version"] != pkg["version"]:
            problems.append(f"{name}: 버전 {info['version']} != {pkg['version']}")
        elif not (info["module"] and _inside(info["module"], Path(overlay)) and _inside(info["metadata"], Path(overlay))):
            problems.append(f"{name}: overlay 밖에서 읽힌다({info['module']})")
    base = lock["base"]["packages"]
    base_found = base_collect({name: name for name in base})
    for name, version in sorted(base.items()):
        info = base_found.get(name)
        if info is None or info["version"] != version:
            problems.append(f"기반 {name}: {None if info is None else info['version']} != {version}")
    if problems:
        raise GuardError(INPUT_PIN_MISMATCH, "패키지 핀 불일치: " + "; ".join(problems))
    return {name: found[name]["version"] for name in names}


def check_offline(lock: dict, env: dict) -> None:
    """Hugging Face 오프라인 변수 두 개가 모두 "1"이어야 한다. 아니면 코드 2다(T5). 기준은 lock이 아니라 고정 값이다."""
    bad = {k: env.get(k) for k, v in REQUIRED_OFFLINE_ENV.items() if env.get(k) != v}
    if bad:
        raise GuardError(INPUT_REJECTED, f"오프라인 변수가 설정되지 않았다: {bad}")


def check_gpu(device: str, env: dict) -> None:
    """CUDA 장치를 쓰면 CUDA_VISIBLE_DEVICES가 정확히 0이어야 한다. 아니면 코드 7이다(T6)."""
    if device.startswith("cuda"):
        check_cuda_env(env)
        if device not in ("cuda", "cuda:0"):
            raise GuardError(INPUT_REJECTED, f"장치는 cuda:0만 쓴다: {device}")


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    c = sub.add_parser("check", help="lock·요구사항·snapshot·패키지·오프라인 변수를 한 번에 검사한다")
    c.add_argument("--lock", default=DEFAULT_LOCK)
    c.add_argument("--requirements", default=DEFAULT_REQUIREMENTS)
    c.add_argument("--snapshot", required=True)
    c.add_argument("--overlay", required=True)
    args = ap.parse_args(argv)
    lock = load_lock(args.lock)
    check_requirements(lock, Path(args.requirements).read_text(encoding="utf-8"))
    check_offline(lock, dict(os.environ))
    report = {"lock_sha256": sha256_file(args.lock), "snapshot": verify_snapshot(args.snapshot, lock),
              "packages": check_packages(lock, args.overlay), "revision": lock["model"]["revision"]}
    print(json.dumps(report, ensure_ascii=False, sort_keys=True, indent=1))


if __name__ == "__main__":
    sys.exit(run_cli(main))
