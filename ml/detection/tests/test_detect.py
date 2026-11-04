from __future__ import annotations

import hashlib
import json
import types
from pathlib import Path, PureWindowsPath

import pytest
from PIL import Image

from detection import owlv2_detect
from detection.tests.conftest import greedy_nms
from guard.exit_codes import INPUT_REJECTED, GuardError, run_cli

# 200x100 사진, 정사각형 한 변 200 기준 좌표의 프로세서 후처리 결과.
BOXES = [
    [10, 10, 60, 60],          # A 남김
    [12, 12, 62, 62],          # B A와 IoU 0.85라 NMS로 제거
    [150, -5, 210, 40],        # C 사진 경계로 잘림
    [100, 50, 110, 95],        # D 폭 10픽셀이라 제거
    [0, 0, 200, 100],          # E 면적 100%라 제거
    [80.5, 20.5, 120.5, 70.5],  # F 반올림 확인(짝수 쪽으로)
]
SCORES = [0.9, 0.8, 0.7, 0.6, 0.5, 0.45678]
LABELS = [0, 1, 2, 3, 0, 4]


def test_postprocess_matches_411(lock):
    """T7: 원 크기 복원·NMS 0.5·16픽셀·95% 필터·정수 상자·점수 넷째 자리가 411 캐시 규칙과 같다."""
    dets = owlv2_detect.postprocess(BOXES, SCORES, LABELS, (200, 100), lock["detector"], greedy_nms)
    assert dets == [
        {"box": [10, 10, 60, 60], "score": 0.9, "query": "a bowl of food", "area": 0.125},
        {"box": [150, 0, 200, 40], "score": 0.7, "query": "a bowl of soup", "area": 0.1},
        {"box": [80, 20, 120, 70], "score": 0.4568, "query": "a dish of side dish", "area": 0.1},
    ]
    assert lock["detector"]["queries"] == ["a bowl of food", "a plate of food", "a bowl of soup", "a bowl of rice",
                                           "a dish of side dish"]
    assert owlv2_detect.postprocess([], [], [], (200, 100), lock["detector"], greedy_nms) == []

    # 리뷰 U5: 질의를 바꾸면 라벨 색인은 새 질의 순서를 따른다.
    det, _, overrides, _ = owlv2_detect.resolve_params(lock, None, None, ["q0", "q1", "q2", "q3", "q4"])
    renamed = owlv2_detect.postprocess(BOXES, SCORES, LABELS, (200, 100), det, greedy_nms)
    assert [d["query"] for d in renamed] == ["q0", "q2", "q4"]
    assert overrides["queries"] == {"lock": lock["detector"]["queries"], "used": ["q0", "q1", "q2", "q3", "q4"]}


def test_reference_nms_matches_torchvision():
    """T7 보조: 시험용 NMS가 서버의 torchvision.ops.nms와 같은 색인을 낸다(torchvision이 있을 때만)."""
    torch = pytest.importorskip("torch")
    ops = pytest.importorskip("torchvision.ops")
    keep = ops.nms(torch.tensor(BOXES, dtype=torch.float32), torch.tensor(SCORES), 0.5).tolist()
    assert keep == greedy_nms(BOXES, SCORES, 0.5)


def test_exif_upright(tmp_path, lock):
    """T8: EXIF 방향 6인 40x20 JPEG는 20x40 정방향으로 읽히고, 상자와 크기가 정방향 좌표로 기록된다."""
    src = tmp_path / "in"
    src.mkdir()
    im = Image.new("RGB", (40, 20), (200, 30, 30))
    exif = im.getexif()
    exif[0x0112] = 6
    im.save(src / "rot.jpg", exif=exif)
    seen = []

    def run_batch(images, names):
        seen.extend((name, image.size) for name, image in zip(names, images))
        return [([[0, 0, 20, 20], [0, 0, 30, 30]], [0.5, 0.4], [0, 1])]

    result, batches = owlv2_detect.detect_files(owlv2_detect.list_inputs(src), run_batch, lock["detector"], 1,
                                                greedy_nms)
    assert seen == [("rot.jpg", (20, 40))]
    assert result["rot.jpg"]["size"] == [20, 40]
    assert [d["box"] for d in result["rot.jpg"]["dets"]] == [[0, 0, 20, 20], [0, 0, 20, 30]]
    assert len(batches) == 1 and batches[0]["images"] == 1


def test_canonical_output():
    """T9: 키 순서와 경로 구분자가 달라도 정규 bytes와 SHA가 같고 경로는 POSIX다."""
    a = {"b.jpg": {"size": [1, 2], "dets": []}, "a.jpg": {"dets": [], "size": [3, 4]},
         "dir": PureWindowsPath("data\\in\\a.jpg")}
    b = {"dir": "data/in/a.jpg", "a.jpg": {"size": [3, 4], "dets": []}, "b.jpg": {"dets": [], "size": [1, 2]}}
    ba, bb = owlv2_detect.canonical_bytes(a), owlv2_detect.canonical_bytes(b)
    assert ba == bb
    assert hashlib.sha256(ba).hexdigest() == hashlib.sha256(bb).hexdigest()
    assert b"\\" not in ba and b'"data/in/a.jpg"' in ba


class FakeBackend:
    def __init__(self, ignore=None):
        self._ignore = ignore
        self._values = {"benchmark": True, "deterministic": False, "allow_tf32": True}

    def __getattr__(self, name):
        if name.startswith("_"):
            raise AttributeError(name)
        return self._values[name]

    def __setattr__(self, name, value):
        if name.startswith("_"):
            object.__setattr__(self, name, value)
        elif name != self._ignore:
            self._values[name] = value


class FakeTorch:
    """결정성 설정을 기억하는 가짜 torch. `ignore`로 지정한 cudnn 설정은 적용되지 않는 것처럼 동작한다."""

    def __init__(self, ignore=None, cuda_initialized=False):
        self._det = False
        self._seed = 12345
        self.backends = types.SimpleNamespace(cudnn=FakeBackend(ignore),
                                              cuda=types.SimpleNamespace(matmul=types.SimpleNamespace(allow_tf32=True)))
        self.cuda = types.SimpleNamespace(is_initialized=lambda: cuda_initialized)

    def use_deterministic_algorithms(self, flag):
        self._det = flag

    def are_deterministic_algorithms_enabled(self):
        return self._det

    def manual_seed(self, seed):
        self._seed = seed

    def initial_seed(self):
        return self._seed


@pytest.mark.parametrize("case", ["ok", "tf32_ignored", "benchmark_ignored", "cuda_initialized"])
def test_determinism_settings(lock, case):
    """T10: 결정성 설정을 CUDA 초기화 전에 모두 적용하고 다시 읽는다. 하나라도 빠지면 코드 2로 거부한다."""
    env = {}
    torch = FakeTorch(ignore={"tf32_ignored": "allow_tf32", "benchmark_ignored": "benchmark"}.get(case),
                      cuda_initialized=case == "cuda_initialized")
    if case == "ok":
        applied = owlv2_detect.configure_determinism(torch, env, lock)
        assert applied == owlv2_detect.expected_determinism(lock)
        assert env["CUBLAS_WORKSPACE_CONFIG"] == ":4096:8"
        assert applied["seed"] == 0 and applied["deterministic_algorithms"] is True
        assert applied["matmul_allow_tf32"] is False and applied["cudnn_allow_tf32"] is False
        return
    with pytest.raises(GuardError) as e:
        owlv2_detect.configure_determinism(torch, env, lock)
    assert e.value.code == INPUT_REJECTED


def test_run_record(lock):
    """T11: 실행 기록에 lock·코드·overlay·revision·입력·장치·배치·결정성이 있고, 바뀐 매개변수는 lock 값과 함께 남는다."""
    lock["inference"].update(batch_size=1, batch_size_fixed=False)  # 커밋된 lock의 배치 고정과 무관하게 본다(S15P31E101-453)
    det, batch, overrides, validated = owlv2_detect.resolve_params(lock, None, None)
    assert det == lock["detector"] and batch == 1 and overrides == {} and validated is False
    det2, batch2, overrides2, _ = owlv2_detect.resolve_params(lock, 0.2, 8, ["x", "y", "z", "u", "v"])
    assert det2["threshold"] == 0.2 and batch2 == 8 and det2["queries"] == ["x", "y", "z", "u", "v"]
    assert overrides2["threshold"] == {"lock": 0.15, "used": 0.2}
    assert overrides2["batch_size"] == {"lock": 1, "used": 8}
    assert overrides2["queries"]["used"] == ["x", "y", "z", "u", "v"]
    for bad in [dict(batch_size=0), dict(threshold=0.0), dict(threshold=1.0), dict(queries=["a", "a"]),
                dict(queries=[" "])]:
        with pytest.raises(GuardError) as e:
            owlv2_detect.resolve_params(lock, bad.get("threshold"), bad.get("batch_size"), bad.get("queries"))
        assert e.value.code == INPUT_REJECTED

    timing = owlv2_detect.timing_summary([{"images": 8, "decode_seconds": 1.0, "infer_seconds": 1.0,
                                           "wall_seconds": 2.5}] + [{"images": 8, "decode_seconds": 0.2,
                                                                     "infer_seconds": 0.2, "wall_seconds": 0.5}] * 2)
    assert timing["warm_images"] == 16 and timing["wall_seconds_per_image"] == 1.0 / 16
    record = owlv2_detect.build_record(
        lock=lock, lock_path=PureWindowsPath(r"C:\repo\ml\detection\env-lock.json"), lock_sha256="l" * 64,
        runner_sha256="r" * 64, code={"files": {"owlv2_env.py": "e" * 64}, "git_commit": "c" * 40, "git_dirty": False},
        overlay=PureWindowsPath(r"C:\envs\overlay"), inputs={"a.jpg": "a" * 64},
        inputs_dir=PureWindowsPath(r"C:\data\in"), output_sha256="o" * 64, device="cuda:0", batch_size=batch2,
        det=det2, overrides=overrides2, determinism=owlv2_detect.expected_determinism(lock),
        determinism_validated=False, packages={"transformers": "4.46.3"}, timing=timing, repeat=1,
        repeat_identical=None)
    doc = json.loads(owlv2_detect.canonical_bytes(record))
    assert doc["env_lock_sha256"] == "l" * 64 and doc["runner_sha256"] == "r" * 64
    assert doc["env_lock_path"] == "C:/repo/ml/detection/env-lock.json" and doc["overlay"] == "C:/envs/overlay"
    assert doc["code"]["git_commit"] == "c" * 40
    assert doc["model"] == {"id": "google/owlv2-base-patch16-ensemble",
                            "revision": "cfd3195ba4ea9592eec887ded089f4c08eff231d"}
    assert doc["inputs"] == {"a.jpg": "a" * 64} and doc["inputs_dir"] == "C:/data/in"
    assert doc["device"] == "cuda:0" and doc["batch_size"] == 8 and doc["params"]["threshold"] == 0.2
    assert doc["batch_size_fixed"] is False and doc["determinism_validated"] is False
    assert doc["overrides"]["threshold"] == {"lock": 0.15, "used": 0.2}
    assert doc["determinism"]["cublas_workspace_config"] == ":4096:8"


@pytest.mark.parametrize("fixed", [False, True])
def test_batch_size_fixed(lock, fixed):
    """T11 보조(리뷰 U4): 배치가 고정되면 다른 배치는 처리량 측정으로만 허용하고, 결정성 확인은 고정 배치에서만 true다."""
    lock["inference"]["batch_size_fixed"] = fixed
    lock["inference"]["batch_size"] = 8
    assert owlv2_detect.resolve_params(lock, None, None)[3] is fixed
    assert owlv2_detect.resolve_params(lock, None, 8)[3] is fixed
    if fixed:
        with pytest.raises(GuardError) as e:
            owlv2_detect.resolve_params(lock, None, 1)
        assert e.value.code == INPUT_REJECTED
    _, batch, overrides, validated = owlv2_detect.resolve_params(lock, None, 1, measure_throughput=True)
    assert batch == 1 and overrides["batch_size"] == {"lock": 8, "used": 1} and validated is False


def test_timing_counts_real_images_and_decode(tmp_path, lock):
    """T11 보조(리뷰 U6): 배치보다 적은 입력도 실제 장수로 나누고, 벽시계 장당 시간에 디코딩이 들어간다."""
    src = tmp_path / "in"
    src.mkdir()
    for i in range(5):
        Image.new("RGB", (32, 32)).save(src / f"{i}.png")
    files = owlv2_detect.list_inputs(src)
    ticks = iter(range(1000))

    def clock():
        return float(next(ticks))

    batches = []
    for _ in range(3):  # 배치 8, 5장, 반복 3회
        _, more = owlv2_detect.detect_files(files, lambda ims, names: [([], [], [])] * len(ims), lock["detector"], 8,
                                            greedy_nms, clock=clock)
        batches += more
    assert [b["images"] for b in batches] == [5, 5, 5]
    assert all(b == {"images": 5, "decode_seconds": 1.0, "infer_seconds": 1.0, "wall_seconds": 3.0} for b in batches)
    timing = owlv2_detect.timing_summary(batches)
    assert timing["warm_images"] == 10 and timing["images"] == 15
    assert timing["wall_seconds_per_image"] == 0.6
    assert timing["decode_seconds_per_image"] == 0.2 and timing["infer_seconds_per_image"] == 0.2
    assert owlv2_detect.timing_summary(batches[:1])["wall_seconds_per_image"] is None


@pytest.mark.parametrize("case", ["direct", "dotdot", "case"])
def test_sealed_path_rejected(tmp_path, monkeypatch, case):
    """T12: 입력이 봉인 경로이면 `..`·대소문자와 무관하게 코드 2이고 출력과 기록을 만들지 않는다."""
    sealed = tmp_path / "data" / ("Vision-Sealed" if case == "case" else "vision-sealed") / "photos"
    sealed.mkdir(parents=True)
    Image.new("RGB", (8, 8)).save(sealed / "x.jpg")
    if case == "dotdot":
        (tmp_path / "data" / "plain").mkdir()
        inputs = tmp_path / "data" / "plain" / ".." / "vision-sealed" / "photos"
    else:
        inputs = sealed
    with pytest.raises(GuardError) as e:
        owlv2_detect.list_inputs(inputs)
    assert e.value.code == INPUT_REJECTED

    monkeypatch.setenv("HF_HUB_OFFLINE", "1")
    monkeypatch.setenv("TRANSFORMERS_OFFLINE", "1")
    out, record = tmp_path / "out.json", tmp_path / "record.json"
    code = run_cli(lambda: owlv2_detect.main(
        ["run", "--snapshot", str(tmp_path / "snap"), "--overlay", str(tmp_path / "ov"), "--inputs", str(inputs),
         "--out", str(out), "--record", str(record), "--device", "cpu"]))
    assert code == INPUT_REJECTED
    assert not out.exists() and not record.exists()


def test_existing_output_rejected(tmp_path, monkeypatch):
    """T12 보조: 출력이 이미 있으면 덮어쓰지 않고 코드 2다."""
    src = tmp_path / "in"
    src.mkdir()
    Image.new("RGB", (8, 8)).save(src / "x.jpg")
    out = tmp_path / "out.json"
    out.write_text("old", encoding="utf-8")
    monkeypatch.setenv("HF_HUB_OFFLINE", "1")
    monkeypatch.setenv("TRANSFORMERS_OFFLINE", "1")
    code = run_cli(lambda: owlv2_detect.main(
        ["run", "--snapshot", str(tmp_path / "snap"), "--overlay", str(tmp_path / "ov"), "--inputs", str(src),
         "--out", str(out), "--record", str(tmp_path / "rec.json"), "--device", "cpu"]))
    assert code == INPUT_REJECTED
    assert out.read_text(encoding="utf-8") == "old"
    assert not Path(tmp_path / "rec.json").exists()
