from __future__ import annotations

import types

import pytest

from detection import owlv2_detect, owlv2_env
from guard.exit_codes import GPU_ENV_REJECTED, INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError


@pytest.mark.parametrize("case", ["ok", "tampered", "missing", "extra", "blob_only"])
def test_snapshot_verify(fake_snapshot, case):
    """T3: 파일 집합·크기·SHA256·blob ID가 lock과 정확히 같을 때만 통과하고, 나머지는 코드 4다."""
    root, lock = fake_snapshot
    if case == "tampered":
        path = root / "model.safetensors"
        data = bytearray(path.read_bytes())
        data[0] ^= 1
        path.write_bytes(bytes(data))
    elif case == "missing":
        (root / "vocab.json").unlink()
    elif case == "extra":
        (root / "pytorch_model.bin").write_bytes(b"pickle")
    elif case == "blob_only":
        lock["model"]["files"]["config.json"]["hf_blob_id"] = "0" * 40
    if case == "ok":
        checked = owlv2_env.verify_snapshot(root, lock)
        assert set(checked) == set(lock["model"]["files"])
        return
    with pytest.raises(GuardError) as e:
        owlv2_env.verify_snapshot(root, lock)
    assert e.value.code == INPUT_PIN_MISMATCH


def _collector(lock, overlay, shared, case):
    def collect(names):
        found = {}
        for name in names:
            pkg = lock["packages"][name]
            found[name] = {"version": pkg["version"], "metadata": str(overlay),
                           "module": str(overlay / pkg["module"] / "__init__.py")}
        if case == "transformers_patch":
            found["transformers"]["version"] = "4.46.4"
        elif case == "shared_hub":
            found["huggingface-hub"] = {"version": "2.3.0", "metadata": str(shared),
                                        "module": str(shared / "huggingface_hub" / "__init__.py")}
        elif case == "outside":
            found["regex"]["module"] = str(shared / "regex" / "__init__.py")
            found["regex"]["metadata"] = str(shared)
        return found

    return collect


def _base(lock):
    return lambda names: {name: {"version": lock["base"]["packages"][name], "metadata": "", "module": None}
                          for name in names}


@pytest.mark.parametrize("case", ["ok", "transformers_patch", "shared_hub", "outside", "base_torch"])
def test_package_pins(tmp_path, lock, case):
    """T4: 네 배포가 overlay에서 정확한 버전으로 읽힐 때만 통과한다. 어긋나면 코드 4이고 배포 이름을 보고한다."""
    overlay, shared = tmp_path / "overlay", tmp_path / "site-packages"
    overlay.mkdir()
    shared.mkdir()
    base = _base(lock)
    if case == "base_torch":
        base = lambda names: {name: {"version": "2.11.0+cpu" if name == "torch" else lock["base"]["packages"][name],
                                     "metadata": "", "module": None} for name in names}
    collect = _collector(lock, overlay, shared, case)
    if case == "ok":
        got = owlv2_env.check_packages(lock, overlay, collect=collect, base_collect=base)
        assert got == {name: pkg["version"] for name, pkg in lock["packages"].items()}
        return
    with pytest.raises(GuardError) as e:
        owlv2_env.check_packages(lock, overlay, collect=collect, base_collect=base)
    assert e.value.code == INPUT_PIN_MISMATCH
    expected = {"transformers_patch": "transformers", "shared_hub": "huggingface-hub", "outside": "regex",
                "base_torch": "기반 torch"}[case]
    assert expected in str(e.value)


@pytest.mark.parametrize("env", [{}, {"HF_HUB_OFFLINE": "1"}, {"TRANSFORMERS_OFFLINE": "1"},
                                 {"HF_HUB_OFFLINE": "0", "TRANSFORMERS_OFFLINE": "1"}])
def test_offline_required(lock, env):
    """T5: 오프라인 변수 둘 중 하나라도 1이 아니면 코드 2다."""
    with pytest.raises(GuardError) as e:
        owlv2_env.check_offline(lock, env)
    assert e.value.code == INPUT_REJECTED
    owlv2_env.check_offline(lock, {"HF_HUB_OFFLINE": "1", "TRANSFORMERS_OFFLINE": "1"})
    # 리뷰 U9: lock의 offline_env가 비어 있어도 고정 값으로 검사한다.
    lock["offline_env"] = {}
    with pytest.raises(GuardError):
        owlv2_env.check_offline(lock, env)


def test_loader_is_local_safetensors_only():
    """T5: 로더는 로컬 파일만, 모델은 safetensors만 읽도록 인자를 넘긴다."""
    calls = []

    class Model:
        def to(self, device):
            calls.append(("to", device))
            return self

        def eval(self):
            return self

    def proc_loader(path, **kw):
        calls.append(("proc", path, kw))
        return "processor"

    def model_loader(path, **kw):
        calls.append(("model", path, kw))
        return Model()

    owl = types.SimpleNamespace(Owlv2Processor=types.SimpleNamespace(from_pretrained=proc_loader),
                                Owlv2ForObjectDetection=types.SimpleNamespace(from_pretrained=model_loader))
    torch = types.SimpleNamespace(float32="float32")
    proc, model = owlv2_detect.load_model("/snap", "cuda:0", torch, owl=owl)
    assert proc == "processor" and isinstance(model, Model)
    assert calls[0] == ("proc", "/snap", {"local_files_only": True})
    assert calls[1] == ("model", "/snap", {"local_files_only": True, "use_safetensors": True, "torch_dtype": "float32"})
    assert calls[2] == ("to", "cuda:0")


@pytest.mark.parametrize("value,ok", [(None, False), ("1", False), ("0,1", False), ("0", True)])
def test_gpu_visible_devices(value, ok):
    """T6: CUDA_VISIBLE_DEVICES가 정확히 0일 때만 GPU 실행을 허용하고 나머지는 코드 7이다."""
    env = {} if value is None else {"CUDA_VISIBLE_DEVICES": value}
    if ok:
        owlv2_env.check_gpu("cuda:0", env)
        return
    with pytest.raises(GuardError) as e:
        owlv2_env.check_gpu("cuda:0", env)
    assert e.value.code == GPU_ENV_REJECTED


def test_gpu_other_index_rejected():
    """T6 보조: 보이는 장치가 0번 하나여도 cuda:1을 고르면 코드 2다. CPU 실행은 GPU 변수를 보지 않는다."""
    with pytest.raises(GuardError) as e:
        owlv2_env.check_gpu("cuda:1", {"CUDA_VISIBLE_DEVICES": "0"})
    assert e.value.code == INPUT_REJECTED
    owlv2_env.check_gpu("cpu", {})
