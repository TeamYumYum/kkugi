from __future__ import annotations

import copy
import hashlib
import json
import re

import pytest

from detection import owlv2_detect, owlv2_env
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError


def _requirements() -> str:
    return owlv2_env.DEFAULT_REQUIREMENTS.read_text(encoding="utf-8")


def test_lock_matches_requirements(lock):
    """T1: 요구사항 파일과 lock의 배포·버전·SHA256이 같고, 모든 핀에 해시가 있으며, 인덱스는 PyPI 하나다."""
    text = _requirements()
    owlv2_env.check_requirements(lock, text)
    lines = [line for line in text.splitlines() if line.strip() and not line.startswith("#")]
    assert [line for line in lines if line.startswith("-")] == ["--index-url https://pypi.org/simple"]
    assert "--extra-index-url" not in text
    for line in lines[1:]:
        assert re.search(r"==\S+ --hash=sha256:[0-9a-f]{64}$", line), line
    assert len(lines) - 1 == len(lock["packages"])

    changed = text.replace(lock["packages"]["transformers"]["sha256"], "0" * 64)
    with pytest.raises(GuardError) as e:
        owlv2_env.check_requirements(lock, changed)
    assert e.value.code == INPUT_PIN_MISMATCH

    extra = text.replace("--index-url https://pypi.org/simple",
                         "--index-url https://pypi.org/simple\n--extra-index-url https://example.invalid/simple")
    with pytest.raises(GuardError) as e:
        owlv2_env.check_requirements(lock, extra)
    assert e.value.code == INPUT_REJECTED

    unhashed = text.replace(" --hash=sha256:" + lock["packages"]["regex"]["sha256"], "")
    with pytest.raises(GuardError) as e:
        owlv2_env.check_requirements(lock, unhashed)
    assert e.value.code == INPUT_REJECTED


@pytest.mark.parametrize("mutate", ["drop_top", "unknown_top", "drop_model_file_key", "unknown_package_key",
                                    "short_revision", "offline_empty", "offline_zero", "other_index", "dtype_fp16", "fixed_not_bool",
                                    "empty_queries"])
def test_lock_schema(tmp_path, lock, mutate):
    """T2: 필수 키가 빠지거나 모르는 키가 있거나 고정 값(오프라인·인덱스·dtype)이 다르면 코드 2다. 원본은 통과한다."""
    assert re.fullmatch(r"[0-9a-f]{40}", lock["model"]["revision"])
    owlv2_env.validate_lock(copy.deepcopy(lock))

    doc = copy.deepcopy(lock)
    if mutate == "drop_top":
        del doc["detector"]
    elif mutate == "unknown_top":
        doc["extra"] = 1
    elif mutate == "drop_model_file_key":
        del doc["model"]["files"]["config.json"]["sha256"]
    elif mutate == "unknown_package_key":
        doc["packages"]["regex"]["extra_index"] = "x"
    elif mutate == "short_revision":
        doc["model"]["revision"] = "main"
    elif mutate == "offline_empty":  # 리뷰 U9: lock을 바꿔 오프라인 강제를 풀 수 없다
        doc["offline_env"] = {}
    elif mutate == "offline_zero":
        doc["offline_env"]["HF_HUB_OFFLINE"] = "0"
    elif mutate == "other_index":
        doc["index_url"] = "https://example.invalid/simple"
    elif mutate == "dtype_fp16":  # 리뷰 U4
        doc["inference"]["dtype"] = "float16"
    elif mutate == "fixed_not_bool":
        doc["inference"]["batch_size_fixed"] = "yes"
    else:
        doc["detector"]["queries"] = []
    path = tmp_path / "env-lock.json"
    path.write_text(json.dumps(doc), encoding="utf-8")
    with pytest.raises(GuardError) as e:
        owlv2_env.load_lock(path)
    assert e.value.code == INPUT_REJECTED


def test_committed_lock_batch_fixed(lock):
    """S15P31E101-453 T1: 커밋된 lock은 V5·V3에서 고른 배치 1로 고정돼 있다."""
    assert lock["inference"]["batch_size"] == 1 and lock["inference"]["batch_size_fixed"] is True


# S15P31E101-429 병합 시점 lock(`aa53521a`, 배치 1·미고정)의 정규 JSON SHA256
LOCK_429_CANONICAL_SHA256 = "5e9fdd15253b3cbd9b4955104d1300357291247d2641eeda233f1e75efed795b"


def test_committed_lock_unchanged_except_batch(lock):
    """S15P31E101-453 T2: 커밋된 lock에서 배치 두 값만 429 값으로 되돌리면 429 lock과 같다. 배치 외 변경이 없다."""
    lock["inference"]["batch_size"] = 1
    lock["inference"]["batch_size_fixed"] = False
    assert hashlib.sha256(owlv2_detect.canonical_bytes(lock)).hexdigest() == LOCK_429_CANONICAL_SHA256
