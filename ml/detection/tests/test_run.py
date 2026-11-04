"""`run()`과 `make_run_batch`를 가짜 transformers로 끝까지 돌린다(리뷰 U2·U3·U10).

가짜 프로세서는 transformers 4.46.3 OWLv2 `post_process_object_detection`의 식을 따른다. 질의 축 최대값에 시그모이드,
`score > threshold`, center→corner, `target_sizes`의 (h, w) 순서로 (w, h, w, h) 배율이다. torch CPU와 torchvision이 있어야 돈다.
"""

from __future__ import annotations

import hashlib
import json
import sys
import types
from pathlib import Path

import pytest
from PIL import Image

from detection import owlv2_detect, owlv2_env
from guard.exit_codes import GPU_ENV_REJECTED, INPUT_PIN_MISMATCH, INPUT_REJECTED, run_cli
from guard.rules import sha256_file

torch = pytest.importorskip("torch")
pytest.importorskip("torchvision")

# 정사각형 정규 좌표(cx, cy, w, h). 한 변 300이면 A [15,15,45,45], B [51,45,69,75], C [60,0,90,30](점수 0.047).
PRED_BOXES = [[0.1, 0.1, 0.1, 0.1], [0.2, 0.2, 0.06, 0.1], [0.25, 0.05, 0.1, 0.1]]
LOGITS = [[2.0, -5, -5, -5, -5], [-5, -5, 0.5, -5, -5], [-3.0, -5, -5, -5, -5]]
EXPECTED = [{"box": [15, 15, 45, 45], "score": 0.8808, "query": "a bowl of food", "area": 0.03},
            {"box": [51, 45, 69, 75], "score": 0.6225, "query": "a bowl of soup", "area": 0.018}]


class FakeInputs(dict):
    def to(self, device):
        return self


class FakeProcessor:
    def __init__(self):
        self.texts = []

    def __call__(self, text, images, return_tensors):
        self.texts.append(text)
        return FakeInputs(pixel_values=torch.zeros(len(images), 3, 4, 4))

    def post_process_object_detection(self, outputs, threshold, target_sizes):
        probs = torch.max(outputs.logits, dim=-1)
        scores, labels = torch.sigmoid(probs.values), probs.indices
        cx, cy, w, h = outputs.pred_boxes.unbind(-1)
        boxes = torch.stack([cx - 0.5 * w, cy - 0.5 * h, cx + 0.5 * w, cy + 0.5 * h], dim=-1)
        img_h, img_w = target_sizes.unbind(1)
        boxes = boxes * torch.stack([img_w, img_h, img_w, img_h], dim=1)[:, None, :]
        return [{"scores": s[s > threshold], "labels": l[s > threshold], "boxes": b[s > threshold]}
                for s, l, b in zip(scores, labels, boxes)]


class FakeModel:
    def __call__(self, pixel_values):
        n = pixel_values.shape[0]
        return types.SimpleNamespace(logits=torch.tensor([LOGITS] * n), pred_boxes=torch.tensor([PRED_BOXES] * n))

    def to(self, device):
        return self

    def eval(self):
        return self


def _images(root: Path) -> Path:
    """가로 300x100, 세로 100x300, EXIF 방향 6으로 저장한 세로 사진을 만든다."""
    root.mkdir(parents=True)
    Image.new("RGB", (300, 100), (10, 20, 30)).save(root / "a_landscape.png")
    Image.new("RGB", (100, 300), (10, 20, 30)).save(root / "b_portrait.png")
    im = Image.new("RGB", (300, 100), (10, 20, 30))
    exif = im.getexif()
    exif[0x0112] = 6
    im.save(root / "c_exif.jpg", exif=exif)
    return root


@pytest.fixture
def restore_torch():
    """run()이 바꾸는 torch 전역 결정성 설정을 테스트 뒤 되돌린다."""
    saved = (torch.are_deterministic_algorithms_enabled(), torch.backends.cudnn.benchmark,
             torch.backends.cudnn.deterministic, torch.backends.cuda.matmul.allow_tf32, torch.backends.cudnn.allow_tf32)
    yield
    torch.use_deterministic_algorithms(saved[0])
    (torch.backends.cudnn.benchmark, torch.backends.cudnn.deterministic, torch.backends.cuda.matmul.allow_tf32,
     torch.backends.cudnn.allow_tf32) = saved[1:]


@pytest.fixture
def env_run(tmp_path, fake_snapshot, monkeypatch, restore_torch):
    """합성 snapshot·lock, 가짜 overlay와 transformers, 사진 3장으로 run() 인자를 만든다."""
    snapshot, lock = fake_snapshot
    lock["inference"].update(batch_size=1, batch_size_fixed=False)  # 커밋된 lock의 배치 고정과 무관하게 본다(S15P31E101-453)
    lock_path = tmp_path / "env-lock.json"
    lock_path.write_text(json.dumps(lock), encoding="utf-8")
    overlay = tmp_path / "overlay"
    overlay.mkdir()
    state = {"transformers": lock["packages"]["transformers"]["version"]}

    def collect(names):
        found = {}
        for name, module in names.items():
            if name in lock["packages"]:
                version = state["transformers"] if name == "transformers" else lock["packages"][name]["version"]
                found[name] = {"version": version, "metadata": str(overlay),
                               "module": str(overlay / module / "__init__.py")}
            else:
                found[name] = {"version": lock["base"]["packages"][name], "metadata": "", "module": None}
        return found

    monkeypatch.setattr(owlv2_env, "installed_distributions", collect)
    proc = FakeProcessor()
    calls = []

    def proc_loader(path, **kw):
        calls.append(("proc", kw))
        return proc

    def model_loader(path, **kw):
        calls.append(("model", kw))
        return FakeModel()

    fake = types.ModuleType("transformers")
    fake.Owlv2Processor = types.SimpleNamespace(from_pretrained=proc_loader)
    fake.Owlv2ForObjectDetection = types.SimpleNamespace(from_pretrained=model_loader)
    monkeypatch.setitem(sys.modules, "transformers", fake)
    inputs = _images(tmp_path / "in")
    out = tmp_path / "out"
    out.mkdir()

    def argv(*extra, device="cpu"):
        return ["run", "--lock", str(lock_path), "--snapshot", str(snapshot), "--overlay", str(overlay),
                "--inputs", str(inputs), "--out", str(out / "det.json"), "--record", str(out / "rec.json"),
                "--raw-dir", str(out / "raw"), "--device", device, *extra]

    env = {"HF_HUB_OFFLINE": "1", "TRANSFORMERS_OFFLINE": "1"}
    return types.SimpleNamespace(lock=lock, lock_path=lock_path, snapshot=snapshot, overlay=overlay, inputs=inputs,
                                 out=out, argv=argv, env=env, proc=proc, calls=calls, state=state)


def _run(env_run, argv, env=None):
    args = owlv2_detect.build_parser().parse_args(argv)
    return run_cli(lambda: owlv2_detect.run(args, environ=dict(env_run.env if env is None else env)))


def test_run_end_to_end(env_run):
    """T7·T11 보조(리뷰 U2·U3·U11): 가로·세로·EXIF 사진이 긴 변 기준으로 복원되고 임계값 이하가 빠진다.

    출력·기록·raw가 모두 생기고, 기록의 실행기 SHA·코드 SHA·입력 SHA·결정성·overlay가 실제 값과 같다.
    """
    env = dict(env_run.env)
    args = owlv2_detect.build_parser().parse_args(env_run.argv("--batch-size", "2"))
    record = owlv2_detect.run(args, environ=env)
    out = json.loads((env_run.out / "det.json").read_text(encoding="utf-8"))
    assert out == {"a_landscape.png": {"size": [300, 100], "dets": EXPECTED},
                   "b_portrait.png": {"size": [100, 300], "dets": EXPECTED},
                   "c_exif.jpg": {"size": [100, 300], "dets": EXPECTED}}
    assert sorted(p.name for p in (env_run.out / "raw").iterdir()) == [f"{n}.npz" for n in sorted(out)]
    assert env_run.proc.texts == [[env_run.lock["detector"]["queries"]] * 2, [env_run.lock["detector"]["queries"]]]
    assert env_run.calls == [("proc", {"local_files_only": True}),
                             ("model", {"local_files_only": True, "use_safetensors": True,
                                        "torch_dtype": torch.float32})]

    rec = json.loads((env_run.out / "rec.json").read_text(encoding="utf-8"))
    assert rec == json.loads(owlv2_detect.canonical_bytes(record))
    detection_dir = Path(owlv2_detect.__file__).resolve().parent
    assert rec["runner_sha256"] == sha256_file(detection_dir / "owlv2_detect.py")
    assert rec["code"]["files"] == {name: sha256_file(detection_dir / name) for name in owlv2_detect.CODE_FILES}
    assert rec["inputs"] == {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in env_run.inputs.iterdir()}
    assert rec["output_sha256"] == hashlib.sha256((env_run.out / "det.json").read_bytes()).hexdigest()
    assert rec["env_lock_sha256"] == sha256_file(env_run.lock_path)
    assert rec["overlay"] == Path(env_run.overlay).resolve().as_posix()
    assert rec["determinism"] == owlv2_detect.expected_determinism(env_run.lock)
    assert env["CUBLAS_WORKSPACE_CONFIG"] == ":4096:8" and torch.are_deterministic_algorithms_enabled()
    assert rec["batch_size"] == 2 and rec["overrides"] == {"batch_size": {"lock": 1, "used": 2}}
    assert rec["determinism_validated"] is False and rec["timing"]["images"] == 3


def test_run_threshold_and_queries(env_run):
    """T7·T11 보조(리뷰 U2·U5): 임계값을 낮추면 점수 0.047 상자가 들어오고, 질의 인자가 프로세서와 라벨에 쓰인다."""
    queries = ["q0", "q1", "q2", "q3", "q4"]
    assert _run(env_run, env_run.argv("--threshold", "0.01", "--queries", *queries)) == 0
    out = json.loads((env_run.out / "det.json").read_text(encoding="utf-8"))
    dets = out["a_landscape.png"]["dets"]
    assert [d["query"] for d in dets] == ["q0", "q2", "q0"] and dets[2]["box"] == [60, 0, 90, 30]
    assert env_run.proc.texts[0] == [queries]
    rec = json.loads((env_run.out / "rec.json").read_text(encoding="utf-8"))
    assert rec["overrides"]["threshold"] == {"lock": 0.15, "used": 0.01}
    assert rec["overrides"]["queries"]["used"] == queries


def _assert_nothing_written(env_run):
    assert sorted(p.name for p in env_run.out.iterdir()) == []


@pytest.mark.parametrize("case", ["offline", "gpu", "snapshot", "packages", "same_paths", "raw_exists"])
def test_run_guard_wiring(env_run, case):
    """T3·T4·T5·T6·T12 보조(리뷰 U3·U10): run()의 각 검사가 걸리면 해당 코드로 끝나고 출력·기록·raw를 만들지 않는다."""
    argv, env, expected = env_run.argv(), None, INPUT_REJECTED
    if case == "offline":
        env = {"HF_HUB_OFFLINE": "1"}
    elif case == "gpu":
        argv, env, expected = env_run.argv(device="cuda:0"), dict(env_run.env, CUDA_VISIBLE_DEVICES="1"), \
            GPU_ENV_REJECTED
    elif case == "snapshot":
        (env_run.snapshot / "config.json").write_bytes(b"tampered")
        expected = INPUT_PIN_MISMATCH
    elif case == "packages":
        env_run.state["transformers"] = "4.46.4"
        expected = INPUT_PIN_MISMATCH
    elif case == "same_paths":
        argv = [a if a != str(env_run.out / "rec.json") else str(env_run.out / "det.json") for a in argv]
    else:
        argv = [a if a != str(env_run.out / "raw") else str(env_run.inputs) for a in argv]
    assert _run(env_run, argv, env) == expected
    _assert_nothing_written(env_run)
    assert env_run.calls == []


def test_run_fixed_batch_rejected(env_run):
    """T11 보조(리뷰 U4): lock의 배치가 고정되면 다른 배치 실행은 코드 2이고, 처리량 측정 인자로만 돈다."""
    env_run.lock["inference"]["batch_size_fixed"] = True
    env_run.lock_path.write_text(json.dumps(env_run.lock), encoding="utf-8")
    assert _run(env_run, env_run.argv("--batch-size", "2")) == INPUT_REJECTED
    _assert_nothing_written(env_run)
    assert _run(env_run, env_run.argv("--batch-size", "2", "--measure-throughput")) == 0
    rec = json.loads((env_run.out / "rec.json").read_text(encoding="utf-8"))
    assert rec["determinism_validated"] is False and rec["batch_size_fixed"] is True
