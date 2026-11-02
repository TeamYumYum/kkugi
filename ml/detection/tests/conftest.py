"""detection 테스트 공용 준비물. 모델·가중치·사진은 쓰지 않고 합성 파일과 가짜 모듈만 쓴다."""

from __future__ import annotations

import copy
import hashlib

import pytest

from detection import owlv2_env


def real_lock() -> dict:
    return owlv2_env.load_lock(owlv2_env.DEFAULT_LOCK)


@pytest.fixture
def lock() -> dict:
    return copy.deepcopy(real_lock())


@pytest.fixture
def fake_snapshot(tmp_path, lock):
    """lock과 같은 파일 이름의 합성 snapshot을 만들고, lock의 파일 핀을 합성 내용으로 바꾼다."""
    root = tmp_path / "snapshot"
    root.mkdir()
    for name, pin in lock["model"]["files"].items():
        data = f"synthetic {name}".encode()
        (root / name).write_bytes(data)
        pin["sha256"] = hashlib.sha256(data).hexdigest()
        pin["bytes"] = len(data)
        if not pin["hf_lfs"]:
            pin["hf_blob_id"] = hashlib.sha1(b"blob %d\0" % len(data) + data).hexdigest()
    return root, lock


def greedy_nms(boxes, scores, iou_threshold):
    """torchvision.ops.nms와 같은 규칙의 참조 구현: 점수 내림차순으로, 남긴 상자와 IoU가 임계값을 넘으면 버린다."""
    from detection.reproduce import iou

    order = sorted(range(len(scores)), key=lambda i: -float(scores[i]))
    keep = []
    for i in order:
        if all(iou([float(v) for v in boxes[i]], [float(v) for v in boxes[k]]) <= iou_threshold for k in keep):
            keep.append(i)
    return keep
