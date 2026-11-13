"""음식 상자 탐지와 `/ai/vision`의 `detect` 경로(S15P31E101-661).

분류 모델은 tests/fixtures/vision_model의 상수 ONNX, 탐지 모델은 tests/fixtures/vision_detector의 상수 ONNX다.
탐지 모델은 3×3 격자의 겹치지 않는 상자 9개를 점수 0.88~0.15로 낸다.
"""

from __future__ import annotations

import io
import json
import logging
import shutil
from pathlib import Path

import numpy as np
import pytest
from fastapi.testclient import TestClient
from PIL import Image

from app.main import app
from app.services import vision_detect, vision_service
from app.services.vision_detect import Detection, DetectorConfig
from app.services.vision_preprocess import Preprocess

FIXTURES = Path(__file__).parent / "fixtures"
CONFIG = DetectorConfig.from_json(json.loads((FIXTURES / "vision_detector" / "detector.json").read_text(encoding="utf-8")))


def _jpeg(size=(200, 100), exif_orientation: int | None = None, paint=None) -> bytes:
    im = Image.new("RGB", size, (200, 120, 60))
    if paint:
        paint(im)
    buf = io.BytesIO()
    if exif_orientation is None:
        im.save(buf, "JPEG", quality=95)
    else:
        exif = Image.Exif()
        exif[0x0112] = exif_orientation
        im.save(buf, "JPEG", quality=95, exif=exif)
    return buf.getvalue()


def _install(cache: Path, name: str, fixture: str, stage: str = "Production") -> Path:
    current = cache / name / "current" / "model"
    shutil.copytree(FIXTURES / fixture, current)
    (cache / name / "meta.json").write_text(json.dumps({"name": name, "version": "3", "stage": stage}), encoding="utf-8")
    return current


@pytest.fixture
def cache(tmp_path: Path, monkeypatch) -> Path:
    root = tmp_path / "model-cache"
    _install(root, "nyamnyam-vision", "vision_model")
    monkeypatch.setenv("MODEL_CACHE_DIR", str(root))
    for name in ("VISION_DETECTOR_MODEL_NAME", "VISION_DETECTOR_STAGE", "VISION_DETECTOR_ENABLED"):
        monkeypatch.delenv(name, raising=False)
    return root


@pytest.fixture
def detector_dir(cache: Path) -> Path:
    return _install(cache, "nyamnyam-vision-detector", "vision_detector")


def _post(client, data=None, image=None):
    return client.post("/ai/vision", files={"image": ("a.jpg", image or _jpeg(), "image/jpeg")}, data=data or {})


class FakeDetector:
    def __init__(self, dets, config=CONFIG, error: Exception | None = None):
        self.dets, self.config, self.error = dets, config, error

    def detect(self, im):
        if self.error:
            raise self.error
        return self.dets


def _grid(n: int) -> list[Detection]:
    return [Detection(10 + 20 * i, 10, 25 + 20 * i, 40, 0.9 - 0.05 * i) for i in range(n)]


# ---- 후처리 ----

def _decode(boxes_scores, size=(100, 100), **overrides):
    cfg = DetectorConfig.from_json({**json.loads((FIXTURES / "vision_detector" / "detector.json").read_text()), **overrides})
    boxes = np.array([[(x0 + x1) / 2 / size[0], (y0 + y1) / 2 / size[1], (x1 - x0) / size[0], (y1 - y0) / size[1]]
                      for x0, y0, x1, y1, _ in boxes_scores], dtype=np.float32)
    scores = np.array([s for *_, s in boxes_scores])
    logits = np.log(scores / (1 - scores))[:, None].astype(np.float32)
    return [(round(d.x0), round(d.y0), round(d.x1), round(d.y1)) for d in vision_detect.decode(logits, boxes, size, cfg)]


def test_postprocess_p3_drops_group_and_inner():
    bowl_a, bowl_b = (5, 5, 45, 45, 0.5), (55, 5, 95, 45, 0.6)
    food_in_a = (15, 15, 35, 35, 0.9)  # 그릇 안 음식 상자가 점수는 더 높다
    table = (2, 2, 98, 48, 0.8)  # 그릇 둘을 묶은 상자
    assert sorted(_decode([bowl_a, bowl_b, food_in_a, table])) == [(5, 5, 45, 45), (55, 5, 95, 45)]
    assert len(_decode([bowl_a, bowl_b, food_in_a, table], postprocess="P0")) == 4


def test_postprocess_lock_rules():
    kept = (10, 10, 50, 50, 0.9)
    overlapping = (14, 10, 54, 50, 0.8)  # IoU 0.82
    tiny = (70, 70, 71, 71, 0.9)  # 한 변이 긴 변의 1/64 미만
    whole = (1, 1, 99, 99, 0.9)  # 면적 96%
    assert _decode([kept, overlapping, tiny, whole]) == [(10, 10, 50, 50)]


def test_box_normalized_rounded_and_clamped():
    x, y, w, h = vision_detect.normalized_box(Detection(-3.0, 33.333333, 1001.0, 66.666666, 0.5), (1000, 100))
    assert (x, y, w, h) == (0.0, 0.3333, 1.0, 0.3334)
    assert x + w <= 1 and y + h <= 1
    for box in [Detection(999.96, 0, 1000, 99.999, 0.5), Detection(123.456, 7.891, 987.654, 99.996, 0.5)]:
        x, y, w, h = vision_detect.normalized_box(box, (1000, 100))
        assert all(round(v, 4) == v for v in (x, y, w, h)) and 0 <= x and 0 <= y and x + w <= 1 and y + h <= 1


def test_detector_config_rejects_unknown_postprocess():
    raw = json.loads((FIXTURES / "vision_detector" / "detector.json").read_text())
    with pytest.raises(ValueError):
        DetectorConfig.from_json({**raw, "postprocess": "P9"})


# ---- /ai/vision ----

def test_detect_false_response_unchanged(detector_dir):
    with TestClient(app) as client:
        body = _post(client).json()
        explicit = _post(client, {"detect": "false"}).json()
    assert set(body) == {"model", "candidates"} and explicit == body
    assert [c["rank"] for c in body["candidates"]] == [1, 2, 3]


def test_detect_true_returns_regions_with_boxes(detector_dir):
    with TestClient(app) as client:
        r = _post(client, {"detect": "true"})
    assert r.status_code == 200, r.text
    body = r.json()
    regions = body["regions"]
    assert [x["region_no"] for x in regions] == [1, 2, 3, 4, 5, 6]  # 상수 탐지 모델의 상위 6개(detector.json 상한)
    assert regions[0]["box"] == {"x": 0.1, "y": 0.1, "width": 0.2, "height": 0.2}
    assert all(1 <= len(x["candidates"]) <= 3 and x["box"] is not None for x in regions)
    assert body["candidates"] == regions[0]["candidates"]
    assert body["detector"] == {"name": "nyamnyam-vision-detector", "version": "3", "stage": "Production"}


def test_detector_json_drives_threshold_and_cap(detector_dir):
    """임계값과 상한은 detector.json에서만 온다. 코드에 적어 두면 이 테스트가 실패한다."""
    path = detector_dir / "detector.json"
    raw = json.loads(path.read_text())
    counts = []
    for threshold, cap in [(0.30, 5), (0.30, 6), (0.10, 4), (0.47, 6)]:
        path.write_text(json.dumps({**raw, "threshold": threshold, "max_boxes": cap}))
        with TestClient(app) as client:
            counts.append(len(_post(client, {"detect": "true"}).json()["regions"]))
    assert counts == [5, 6, 4, 3]


def test_cap_above_contract_limit_disables_detection(detector_dir):
    """Spring은 영역 7개 이상을 INVALID_RESPONSE로 버린다. 그런 detector.json으로는 탐지를 켜지 않는다."""
    path = detector_dir / "detector.json"
    path.write_text(json.dumps({**json.loads(path.read_text()), "max_boxes": 7}))
    with TestClient(app) as client:
        health = client.get("/ai/health").json()
        regions = _post(client, {"detect": "true"}).json()["regions"]
    assert health["vision_detector"]["ready"] is False and health["vision_model"]["ready"] is True
    assert [x["box"] for x in regions] == [None]


@pytest.mark.parametrize("dets", [[], _grid(1)])
def test_single_or_zero_box_falls_back_to_whole_photo(detector_dir, monkeypatch, dets):
    with TestClient(app) as client:
        plain = _post(client).json()
        monkeypatch.setattr(vision_service, "_detector", FakeDetector(dets))
        body = _post(client, {"detect": "true"}).json()
    assert body["regions"] == [{"region_no": 1, "box": None, "candidates": plain["candidates"]}]
    assert "detector" not in body


def test_detector_error_falls_back(detector_dir, monkeypatch):
    with TestClient(app) as client:
        monkeypatch.setattr(vision_service, "_detector", FakeDetector([], error=RuntimeError("boom")))
        r = _post(client, {"detect": "true"})
    assert r.status_code == 200 and [x["box"] for x in r.json()["regions"]] == [None]


def test_cap_limits_regions():
    cfg = DetectorConfig.from_json({**json.loads((FIXTURES / "vision_detector" / "detector.json").read_text()), "max_boxes": 5})
    boxes = np.array([[0.05 + 0.1 * i, 0.5, 0.08, 0.3] for i in range(9)], dtype=np.float32)
    scores = np.array([0.9 - 0.05 * i for i in range(9)])
    dets = vision_detect.decode(np.log(scores / (1 - scores))[:, None].astype(np.float32), boxes, (1000, 100), cfg)
    assert [round(d.score, 2) for d in dets] == [0.9, 0.85, 0.8, 0.75, 0.7]


def test_deadline_stops_cropping(detector_dir, monkeypatch):
    with TestClient(app) as client:
        now = {"t": 0.0}
        monkeypatch.setattr(vision_service, "_clock", lambda: now["t"])
        classify = vision_service._vision.classify

        def slow_classify(im, top_k):
            now["t"] += 1.5
            return classify(im, top_k)

        monkeypatch.setattr(vision_service._vision, "classify", slow_classify)
        monkeypatch.setattr(vision_service, "_detector", FakeDetector(_grid(6)))
        regions = _post(client, {"detect": "true"}).json()["regions"]
    # 크롭 3개(4.5초) 뒤 다음 예상 1.8초를 더하면 6.3초라 하나 더 하고, 6.0초에서는 7.8초가 되어 멈춘다
    assert [x["region_no"] for x in regions] == [1, 2, 3, 4]
    assert now["t"] <= vision_service.DEADLINE_SECONDS


def test_busy_detector_falls_back_without_waiting(detector_dir, monkeypatch):
    with TestClient(app) as client:
        assert vision_service._detect_lock.acquire(blocking=False)
        try:
            body = _post(client, {"detect": "true"}).json()
        finally:
            vision_service._detect_lock.release()
        again = _post(client, {"detect": "true"}).json()
    assert [x["box"] for x in body["regions"]] == [None]
    assert len(again["regions"]) == 6  # 잠금이 풀리면 다시 탐지한다


def test_no_detector_model_keeps_vision_ready(cache):
    with TestClient(app) as client:
        health = client.get("/ai/health").json()
        r = _post(client, {"detect": "true"})
    assert health["vision_model"]["ready"] is True
    assert health["vision_detector"] == {"loaded": False, "ready": False, "name": None, "version": None, "stage": None, "source": None}
    assert r.status_code == 200 and [x["box"] for x in r.json()["regions"]] == [None]


def test_incomplete_detector_artifacts_disable_detection(detector_dir):
    (detector_dir / "detector.json").unlink()
    with TestClient(app) as client:
        health = client.get("/ai/health").json()
        r = _post(client, {"detect": "true"})
    assert health["vision_model"]["ready"] is True
    assert health["vision_detector"]["loaded"] is True and health["vision_detector"]["ready"] is False
    assert r.status_code == 200 and [x["box"] for x in r.json()["regions"]] == [None]


def test_detector_disabled_by_env(detector_dir, monkeypatch):
    monkeypatch.setenv("VISION_DETECTOR_ENABLED", "false")
    with TestClient(app) as client:
        health = client.get("/ai/health").json()
        r = _post(client, {"detect": "true"})
    assert health["vision_detector"]["loaded"] is False and health["vision_detector"]["ready"] is False
    assert [x["box"] for x in r.json()["regions"]] == [None]


def test_crop_failure_drops_region_and_all_failures_fall_back(detector_dir, monkeypatch):
    with TestClient(app) as client:
        classify = vision_service._vision.classify
        calls = {"n": 0}

        def flaky(im, top_k):
            calls["n"] += 1
            if calls["n"] == 2:
                raise RuntimeError("crop")
            return classify(im, top_k)

        monkeypatch.setattr(vision_service, "_detector", FakeDetector(_grid(3)))
        monkeypatch.setattr(vision_service._vision, "classify", flaky)
        partial = _post(client, {"detect": "true"}).json()["regions"]

        def broken(im, top_k):
            raise RuntimeError("crop")

        monkeypatch.setattr(vision_service._vision, "classify", broken)
        none_left = _post(client, {"detect": "true"}).json()["regions"]
    assert [x["region_no"] for x in partial] == [1, 2] and partial[1]["box"]["x"] == 0.25  # 둘째 상자가 빠지고 번호를 다시 매긴다
    assert [x["box"] for x in none_left] == [None]


def test_single_remaining_region_falls_back_to_whole_photo(detector_dir, monkeypatch):
    """크롭 실패나 마감으로 영역이 하나만 남으면 상자 하나짜리 결과가 아니라 사진 전체 영역이다."""
    with TestClient(app) as client:
        plain = _post(client).json()
        classify = vision_service._vision.classify
        calls = {"n": 0}

        def only_first_works(im, top_k):
            calls["n"] += 1
            if calls["n"] > 1:
                raise RuntimeError("crop")
            return classify(im, top_k)

        monkeypatch.setattr(vision_service, "_detector", FakeDetector(_grid(3)))
        monkeypatch.setattr(vision_service._vision, "classify", only_first_works)
        after_failures = _post(client, {"detect": "true"}).json()

        now = {"t": 0.0}
        monkeypatch.setattr(vision_service, "_clock", lambda: now["t"])

        def very_slow(im, top_k):
            now["t"] += 6.5
            return classify(im, top_k)

        monkeypatch.setattr(vision_service._vision, "classify", very_slow)
        after_deadline = _post(client, {"detect": "true"}).json()
    for body in (after_failures, after_deadline):
        assert body["regions"] == [{"region_no": 1, "box": None, "candidates": plain["candidates"]}] and "detector" not in body


def test_classifier_with_exif_transpose_gets_upright_crop_once(detector_dir, cache, monkeypatch):
    """분류기가 EXIF를 적용하는 설정(운영 v2)이면 세운 크롭을 그대로 받는다. 크롭에 방향 값이 남아 한 번 더 돌면 안 된다."""
    path = cache / "nyamnyam-vision" / "current" / "model" / "preprocess.json"
    path.write_text(json.dumps({**json.loads(path.read_text()), "exif_transpose": True}))
    seen = []
    with TestClient(app) as client:
        assert vision_service._vision.preprocess.exif_transpose is True
        call = Preprocess.__call__

        def record(self, im):
            seen.append((im.size, im.getexif().get(0x0112)))
            return call(self, im)

        monkeypatch.setattr(Preprocess, "__call__", record)
        monkeypatch.setattr(vision_service, "_detector", FakeDetector([Detection(50, 0, 100, 100, 0.9), Detection(0, 100, 50, 200, 0.8)]))
        regions = _post(client, {"detect": "true"}, _jpeg((200, 100), 6, _quadrants)).json()["regions"]
    assert len(regions) == 2
    assert seen == [((50, 100), None), ((50, 100), None)]  # 정방향(100×200)에서 자른 그대로이고 방향 값이 없다


def test_large_jpeg_is_decoded_reduced_for_detection(detector_dir, monkeypatch):
    sizes = []

    class Recorder(FakeDetector):
        def detect(self, im):
            sizes.append(im.size)
            return []

    with TestClient(app) as client:
        monkeypatch.setattr(vision_service, "_detector", Recorder([]))
        assert _post(client, {"detect": "true"}, _jpeg((4032, 3024))).status_code == 200
    assert sizes == [(2016, 1512)]  # 12MP는 DCT 축소 1/2로 연다. 긴 변 1536 이상으로 남는 가장 작은 크기다


def _quadrants(im):
    """왼쪽 위만 빨강, 나머지는 파랑."""
    im.paste((0, 0, 255), (0, 0, im.width, im.height))
    im.paste((255, 0, 0), (0, 0, im.width // 2, im.height // 2))


def test_exif_rotated_photo_boxes_are_upright_and_crop_follows_classifier(detector_dir, monkeypatch):
    """EXIF 6 사진(저장 200×100, 정방향 100×200). box는 정방향 기준이고, 크롭은 분류기가 보는 방향으로 들어간다."""
    seen: dict = {}

    class Recorder(FakeDetector):
        def detect(self, im):
            seen["upright_size"] = im.size
            seen["upright_top_right"] = im.getpixel((im.width - 5, 5))
            return [Detection(50, 0, 100, 100, 0.9), Detection(0, 100, 50, 200, 0.8)]  # 정방향의 오른쪽 위, 왼쪽 아래

    with TestClient(app) as client:
        classify = vision_service._vision.classify

        def record(im, top_k):
            seen.setdefault("crops", []).append((im.size, im.getpixel((im.width // 2, im.height // 2))))
            return classify(im, top_k)

        monkeypatch.setattr(vision_service, "_detector", Recorder([]))
        monkeypatch.setattr(vision_service._vision, "classify", record)
        assert vision_service._vision.preprocess.exif_transpose is False
        regions = _post(client, {"detect": "true"}, _jpeg((200, 100), 6, _quadrants)).json()["regions"]
    # 방향 6은 시계 방향 90도 회전으로 세운다. 저장 사진의 왼쪽 위(빨강)가 정방향의 오른쪽 위로 간다
    assert seen["upright_size"] == (100, 200) and seen["upright_top_right"][0] > 200
    assert regions[0]["box"] == {"x": 0.5, "y": 0.0, "width": 0.5, "height": 0.5}
    # 분류기는 EXIF를 적용하지 않고 본다. 크롭은 원본 방향으로 되돌아가 가로 100×세로 50이 된다
    assert seen["crops"][0][0] == (100, 50) and seen["crops"][0][1][0] > 200
    assert seen["crops"][1][0] == (100, 50) and seen["crops"][1][1][2] > 200


def test_sessions_use_two_intra_op_threads(detector_dir, monkeypatch):
    import onnxruntime as ort

    created = []
    real = ort.InferenceSession

    def spy(*args, **kwargs):
        created.append(kwargs.get("sess_options"))
        return real(*args, **kwargs)

    monkeypatch.setattr(ort, "InferenceSession", spy)
    with TestClient(app):
        pass
    assert len(created) == 2 and all(o is not None and o.intra_op_num_threads == 2 for o in created)


def test_stage_timing_log_has_no_photo_or_food_name(detector_dir, caplog):
    with TestClient(app) as client, caplog.at_level(logging.INFO, logger="ai.vision_service"):
        body = client.post("/ai/vision", files={"image": ("secret-lunch.jpg", _jpeg(), "image/jpeg")}, data={"detect": "true"}).json()
    lines = [r.getMessage() for r in caplog.records if r.getMessage().startswith("vision detect ")]
    assert len(lines) == 1
    line = lines[0]
    for key in ("boxes=6", "regions=6", "detect_ms=", "classify_ms=", "total_ms=", "fallback=None"):
        assert key in line
    names = {c["name"] for region in body["regions"] for c in region["candidates"]}
    assert "secret-lunch" not in line and not any(name in line for name in names)


def test_openapi_has_region_schema():
    schemas = app.openapi()["components"]["schemas"]
    assert {"regions", "detector"} <= set(schemas["VisionResponse"]["properties"])
    assert {"region_no", "box", "candidates"} <= set(schemas["VisionRegion"]["properties"])
    assert set(schemas["VisionBox"]["properties"]) == {"x", "y", "width", "height"}
