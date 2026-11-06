"""S3 동시 탐지 드라이버 `crop_source detect`(플랜 2.3, Q-434-12 A, 보충 리뷰 G1~G5·G7). 모델 대신 가짜 탐지 모듈을 자식으로 띄운다."""

from __future__ import annotations

import json
import random
from pathlib import Path

import pytest

from guard.exit_codes import GPU_ENV_REJECTED, INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError
from guard.ledger import Ledger
from training.w09a import common, crop_source
from training.w09a.tests.conftest import convert, sha, write_union

# owlv2_detect run과 같은 인자·출력 형식을 흉내 낸다. 결정성 확인은 실제 실행기처럼 lock의 배치 고정 여부로 정한다.
# 환경 변수로 실패·덮어쓰기를 일으키고, 시작·끝 시각과 CUDA 변수를 기록에 남긴다
FAKE = '''
import hashlib, json, os, sys, time
from pathlib import Path
start = time.time()
a = dict(zip(sys.argv[2::2], sys.argv[3::2]))
inputs = Path(a["--inputs"])
if inputs.name in os.environ.get("FAKE_FAIL", "").split(","):
    sys.exit(3)
lock_path = Path(os.environ["FAKE_LOCK"])
lock = json.loads(lock_path.read_text(encoding="utf-8"))
files = sorted(p for p in inputs.iterdir())
det = {p.name: {"size": [100, 80], "dets": [{"box": [20, 15, 80, 65], "score": 0.5, "query": "q", "area": 0.3}]} for p in files}
data = (json.dumps(det, sort_keys=True) + "\\n").encode("utf-8")
time.sleep(float(os.environ.get("FAKE_SLEEP", "0")))
Path(a["--out"]).write_bytes(data)
over = {"threshold": {"lock": 0.15, "used": 0.3}} if os.environ.get("FAKE_OVERRIDE") else {}
rec = {"env_lock_sha256": hashlib.sha256(lock_path.read_bytes()).hexdigest(),
       "determinism_validated": lock["inference"]["batch_size_fixed"] is True, "output_sha256": hashlib.sha256(data).hexdigest(),
       "overrides": over, "params": lock["detector"], "inputs": {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in files},
       "omp_num_threads": os.environ.get("OMP_NUM_THREADS"), "cuda": os.environ.get("CUDA_VISIBLE_DEVICES"),
       "mkl": os.environ.get("MKL_NUM_THREADS"), "openblas": os.environ.get("OPENBLAS_NUM_THREADS"),
       "numexpr": os.environ.get("NUMEXPR_NUM_THREADS"),
       "argv": sys.argv[1:], "start": start, "end": time.time()}
Path(a["--record"]).write_text(json.dumps(rec), encoding="utf-8")
'''


@pytest.fixture
def fake_env(tmp_path, monkeypatch):
    mod = tmp_path / "fakemods"
    mod.mkdir()
    (mod / "fakedet.py").write_text(FAKE, encoding="utf-8")
    monkeypatch.setenv("PYTHONPATH", str(mod))
    monkeypatch.setenv("FAKE_LOCK", str(crop_source.LOCK))
    monkeypatch.setenv("CUDA_VISIBLE_DEVICES", "0")
    for var in ("FAKE_FAIL", "FAKE_OVERRIDE", "FAKE_SLEEP"):
        monkeypatch.delenv(var, raising=False)
    return monkeypatch


def _stage(tmp: Path, per_split: int | None, extra: list[str] | None = None) -> tuple[Path, dict]:
    u = write_union(tmp)
    ds = convert(tmp, u)
    argv = ["stage", "--dataset", str(ds["dir"]), "--labels-sha", ds["labels_sha"], "--image-root", str(u["union"]),
            "--out-dir", str(tmp / "stage"), "--link-mode", "copy", "--ledger", str(tmp / "ledger.jsonl"), "--run-id", "stage"]
    argv += extra if extra is not None else ["--train-sample", "6", "--chunks-per-split", str(per_split)]
    doc = crop_source.main(argv)
    return tmp / "stage" / crop_source.STAGE_NAME, doc


def _detect(tmp: Path, stage: Path, out: str = "det", k: int = 2, only: list[str] | None = None) -> list[str]:
    return ["detect", "--stage", str(stage), "--stage-sha", sha(stage), "--snapshot", str(tmp), "--overlay", str(tmp),
            "--processes", str(k), "--cpus", "8", "--detector-module", "fakedet", "--out-dir", str(tmp / out),
            "--ledger", str(tmp / "ledger.jsonl"), "--run-id", out, *(["--only", *only] if only else [])]


def _match(tmp: Path, stage: Path, out: str, *detects: Path) -> list[str]:
    return ["match", "--stage", str(stage), "--stage-sha", sha(stage), *[x for d in detects for x in ("--detect", str(d), sha(d))],
            "--out-dir", str(tmp / out), "--ledger", str(tmp / "ledger.jsonl"), "--run-id", out]


def test_assign_and_split_are_deterministic():
    """조각 분할은 입력 순서와 무관하고, 묶음 안에서는 val 조각이 먼저다(G4). 분할마다 K의 배수 조각이면 묶음 장수가 고르다."""
    names = [f"val-{i:03d}" for i in range(16)] + [f"train-{i:03d}" for i in range(16)]
    shuffled = names[:]
    random.Random(1).shuffle(shuffled)
    groups = crop_source.assign(shuffled, 8)
    assert groups == crop_source.assign(names, 8) and len(groups) == 8
    assert groups[0] == ["val-000", "val-008", "train-000", "train-008"]
    assert all(g[0].startswith("val-") and g[-1].startswith("train-") for g in groups)
    assert crop_source.assign(["train-001", "val-000", "c"], 8) == [["val-000"], ["c"], ["train-001"]]
    with pytest.raises(GuardError) as e:
        crop_source.assign(names, 0)
    assert e.value.code == INPUT_REJECTED
    rows = list(range(140_000))
    parts = crop_source.split_rows(rows, None, 64)
    assert len(parts) == 64 and sum(parts, []) == rows and {len(p) for p in parts} == {2187, 2188}
    assert crop_source.split_rows([1, 2], None, 8) == [[1], [2]] and crop_source.split_rows([1, 2, 3], 2, None) == [[1, 2], [3]]


def test_balance_checked_before_launch(tmp_path, fake_env):
    """G2: 묶음별 장수를 결과에 남기고, 최대·최소 차이가 조각 하나보다 크면 띄우지 않는다."""
    chunks = {"val-000": {"items": dict.fromkeys(range(5))}, "train-000": {"items": dict.fromkeys(range(5))},
              "train-001": {"items": dict.fromkeys(range(5))}}
    assert crop_source.check_balance([["val-000", "train-001"], ["train-000"]], chunks) == [10, 5]
    chunks["train-000"]["items"] = dict.fromkeys(range(1))  # 묶음 장수 10·1, 차이 9 > 조각 하나 5
    with pytest.raises(GuardError) as e:
        crop_source.check_balance([["val-000", "train-001"], ["train-000"]], chunks)
    assert e.value.code == INPUT_REJECTED

    # 조각 크기가 제각각인 stage(val 2조각·train 6조각)를 3묶음에 나누면 묶음 0에 큰 조각 둘(val-000·train-001)이 몰린다
    stage, _ = _stage(tmp_path, None, ["--train-sample", "6", "--chunk-size", "1"])
    stage_doc = json.loads(stage.read_text(encoding="utf-8"))
    for c in stage_doc["chunks"]:
        if c["name"] in ("val-000", "train-001"):
            c["items"] = {f"{c['name']}-{i}": {} for i in range(9)}
    bad = tmp_path / "bad-stage.json"
    bad.write_text(json.dumps(stage_doc), encoding="utf-8")
    with pytest.raises(GuardError) as e:  # 묶음 장수 19·3·2, 차이 17 > 조각 하나 9
        crop_source.main(_detect(tmp_path, bad, "unbalanced", k=3))
    assert e.value.code == INPUT_REJECTED and not (tmp_path / "unbalanced").exists()


def test_detect_runs_groups_and_feeds_match(tmp_path, fake_env):
    """K묶음이 동시에 돌고(시각 겹침, CUDA 변수 "0"), 끝나면 조각 기록을 F3 대조로 확인한다. match는 그 결과로 크롭 원천을 만든다."""
    fake_env.setenv("FAKE_SLEEP", "1.5")
    stage, _ = _stage(tmp_path, 2)
    doc = crop_source.main(_detect(tmp_path, stage))
    assert doc["groups"] == [["val-000", "train-000"], ["val-001", "train-001"]] and doc["omp_num_threads"] == 4
    assert doc["group_images"] == [4, 4] and doc["failed"] == []
    assert set(doc["exit_codes"].values()) == {0} and sorted(doc["chunks"]) == ["train-000", "train-001", "val-000", "val-001"]
    recs = {n: json.loads((tmp_path / "det" / f"{n}.rec.json").read_text(encoding="utf-8")) for n in doc["chunks"]}
    assert all(r["cuda"] == "0" and r["omp_num_threads"] == r["mkl"] == r["openblas"] == r["numexpr"] == "4"
               for r in recs.values())
    assert set(doc["runtime"]) == {"cpu_count", "env"} and set(doc["runtime"]["env"]) == {
        "OMP_NUM_THREADS", "MKL_NUM_THREADS", "OPENBLAS_NUM_THREADS", "NUMEXPR_NUM_THREADS"}  # torch 없는 도구도 남긴다
    assert all("--threshold" not in r["argv"] and "--queries" not in r["argv"] and "--lock" not in r["argv"] for r in recs.values())
    assert recs["val-000"]["end"] <= recs["train-000"]["start"]  # 묶음 안에서는 val이 먼저(G4)
    assert recs["val-001"]["start"] < recs["val-000"]["end"] and recs["val-000"]["start"] < recs["val-001"]["end"]  # 묶음끼리 겹침(G5)
    row = [r for r in Ledger(tmp_path / "ledger.jsonl").rows() if r["stage"] == "S3-detect"][-1]
    assert row["exit_code"] == 0 and row["output_sha"] == sha(tmp_path / "det" / crop_source.DETECT_NAME)

    det = tmp_path / "det" / crop_source.DETECT_NAME
    out = crop_source.main(_match(tmp_path, stage, "m", det))
    assert out["report"]["train"]["matched"] == 6 and (tmp_path / "m" / crop_source.CROPS_NAME).exists()
    (tmp_path / "det" / "train-000.det.json").write_text("{}", encoding="utf-8")  # detect 결과 뒤에 바뀐 조각 출력
    with pytest.raises(GuardError) as e:
        crop_source.main(_match(tmp_path, stage, "m2", det))
    assert e.value.code == INPUT_PIN_MISMATCH


def test_child_failure_then_only_rerun(tmp_path, fake_env):
    """G3: 자식이 실패해도 성공 조각은 대조해 SHA를 남기고 종료 코드 11이다. --only로 실패 조각만 다시 돌려 match에 함께 준다."""
    stage, _ = _stage(tmp_path, 2)
    fake_env.setenv("FAKE_FAIL", "val-001")
    argv = _detect(tmp_path, stage)
    assert common.cli(lambda: crop_source.main(argv)) == common.CHILD_FAILED
    first = tmp_path / "det" / crop_source.DETECT_NAME
    doc = json.loads(first.read_text(encoding="utf-8"))
    assert doc["exit_codes"]["val-001"] == 3 and doc["failed"] == ["val-001"]
    assert sorted(doc["chunks"]) == ["train-000", "train-001", "val-000"]  # 같은 묶음의 뒤 조각 train-001도 돌았다
    assert doc["chunks"]["train-000"]["record"] == sha(tmp_path / "det" / "train-000.rec.json")
    row = [r for r in Ledger(tmp_path / "ledger.jsonl").rows() if r["stage"] == "S3-detect"][-1]
    assert row["exit_code"] == common.CHILD_FAILED

    with pytest.raises(GuardError) as e:  # 원 결과만으로는 조각이 모자란다
        crop_source.main(_match(tmp_path, stage, "m0", first))
    assert e.value.code == INPUT_REJECTED
    fake_env.delenv("FAKE_FAIL")
    redo = crop_source.main(_detect(tmp_path, stage, "redo", only=["val-001"]))
    assert redo["groups"] == [["val-001"]] and sorted(redo["chunks"]) == ["val-001"] and redo["only"] == ["val-001"]
    second = tmp_path / "redo" / crop_source.DETECT_NAME
    out = crop_source.main(_match(tmp_path, stage, "m1", first, second))
    assert out["report"]["val"]["total"] == 2 and out["report"]["train"]["total"] == 6
    with pytest.raises(GuardError) as e:  # 같은 조각이 두 결과에 있으면 어느 쪽을 쓸지 정하지 않는다
        crop_source.main(_match(tmp_path, stage, "m2", first, first))
    assert e.value.code == INPUT_REJECTED
    with pytest.raises(GuardError) as e:
        crop_source.main(_detect(tmp_path, stage, "redo2", only=["val-009"]))
    assert e.value.code == INPUT_REJECTED


def test_detect_checks_lock_records_and_gpu_env(tmp_path, fake_env):
    """G1: 커밋된 lock이 배치 미고정이면 띄우지 않는다(코드 4). 덮어쓴 자식 기록도 코드 4. CUDA 변수가 0이 아니면 코드 7."""
    stage, _ = _stage(tmp_path, 1)
    real = crop_source.lock_reference

    def unfixed(*a):
        lock_sha, commit, lock = real(*a)
        return lock_sha, commit, {**lock, "inference": {**lock["inference"], "batch_size_fixed": False}}

    fake_env.setattr(crop_source, "lock_reference", unfixed)
    with pytest.raises(GuardError) as e:
        crop_source.main(_detect(tmp_path, stage, "u", k=1))
    assert e.value.code == INPUT_PIN_MISMATCH and not (tmp_path / "u").exists()
    fake_env.setattr(crop_source, "lock_reference", real)

    fake_env.setenv("FAKE_OVERRIDE", "1")
    with pytest.raises(GuardError) as e:
        crop_source.main(_detect(tmp_path, stage, "d1", k=1))
    assert e.value.code == INPUT_PIN_MISMATCH and not (tmp_path / "d1" / crop_source.DETECT_NAME).exists()
    fake_env.delenv("FAKE_OVERRIDE")
    for value in ("0,1", "1", ""):
        fake_env.setenv("CUDA_VISIBLE_DEVICES", value)
        with pytest.raises(GuardError) as e:
            crop_source.main(_detect(tmp_path, stage, f"g{value.replace(',', '')}", k=1))
        assert e.value.code == GPU_ENV_REJECTED
    with pytest.raises(SystemExit):  # 자식은 커밋된 lock만 쓰므로 다른 lock 경로는 받지 않는다(G8)
        crop_source.main(_detect(tmp_path, stage, "l", k=1) + ["--lock", str(tmp_path / "x.json")])


def test_stage_defaults_and_size_args(tmp_path):
    """G5·G7: stage의 기본 train 표본은 140,000장이다. 조각 크기·조각 수가 0이면 코드 2다."""
    stage, doc = _stage(tmp_path, None, ["--chunks-per-split", "64"])
    assert doc["train_sample"] == 140_000 and doc["chunks_per_split"] == 64
    for flag in ("--chunk-size", "--chunks-per-split"):
        with pytest.raises(GuardError) as e:
            crop_source.main(["stage", "--dataset", str(tmp_path / "ds"), "--labels-sha", "0" * 64, "--image-root", str(tmp_path),
                              flag, "0", "--out-dir", str(tmp_path / f"z{flag}"), "--ledger", str(tmp_path / "ledger.jsonl"),
                              "--run-id", "z"])
        assert e.value.code == INPUT_REJECTED


def test_detect_cpu_budget(tmp_path, fake_env):
    """434 CPU 재발 방지 C3: detect의 기본 CPU 합계는 48이고, 그보다 크거나 프로세스 수보다 작으면 띄우지 않는다."""
    stage, _ = _stage(tmp_path, 1)
    assert crop_source.DETECT_CPUS == common.CPU_BUDGET == 48
    for cpus, k in (("49", 2), ("1", 2)):
        argv = _detect(tmp_path, stage, f"c{cpus}", k=k)
        argv[argv.index("--cpus") + 1] = cpus
        with pytest.raises(GuardError) as e:
            crop_source.main(argv)
        assert e.value.code == INPUT_REJECTED and not (tmp_path / f"c{cpus}").exists()
