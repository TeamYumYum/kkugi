"""`POST /ai/vision` 계약과 서빙 동작(S15P31E101-88). 모델은 tests/fixtures의 상수 ONNX(클래스 1 '돼지고기김치찌개'가 1위)."""

from __future__ import annotations

import io
import json
import shutil
from pathlib import Path

import pytest
from fastapi.testclient import TestClient
from PIL import Image

from app.main import app
from app.model_loader import LoadedModel
from app.services import vision_service

FIXTURE = Path(__file__).parent / "fixtures" / "vision_model"


def _jpeg(size=(120, 90)) -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", size, (200, 120, 60)).save(buf, "JPEG")
    return buf.getvalue()


def _png(size) -> bytes:
    buf = io.BytesIO()
    Image.new("L", size, 0).save(buf, "PNG")
    return buf.getvalue()


@pytest.fixture
def model_cache(tmp_path: Path, monkeypatch) -> Path:
    """model_loader가 캐시에서 모델을 찾도록 fixture 폴더를 캐시 구조(`<name>/current/`, meta.json)로 복사한다."""
    cache = tmp_path / "model-cache"
    current = cache / "nyamnyam-vision" / "current" / "model"  # MLflow가 model/ 아래로 내려주는 모양
    shutil.copytree(FIXTURE, current)
    (cache / "nyamnyam-vision" / "meta.json").write_text(json.dumps({"name": "nyamnyam-vision", "version": "7", "stage": "Production"}), encoding="utf-8")
    monkeypatch.setenv("MODEL_CACHE_DIR", str(cache))
    return cache


def test_vision_returns_top3_candidates_without_nutrition(model_cache):
    """후보는 음식만 알린다. 영양과 추정한 양은 Meal이 음식 목록에서 가져오므로 응답에 없다(Q-MEAL-05, MR !67 리뷰)."""
    with TestClient(app) as client:
        vision_model = client.get("/ai/health").json()["vision_model"]
        assert vision_model["loaded"] is True and vision_model["ready"] is True and vision_model["version"] == "7"
        r = client.post("/ai/vision", files={"image": ("a.jpg", _jpeg(), "image/jpeg")})
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["model"] == {"name": "nyamnyam-vision", "version": "7", "stage": "Production"}
    cands = body["candidates"]
    assert all(set(c) == {"rank", "code", "name", "confidence"} for c in cands)
    assert [c["rank"] for c in cands] == [1, 2, 3]
    # fixture 로짓: 쌀밥 0.5, 김치찌개 3.0, 김밥 1.5, 광어회 0.0
    assert [c["name"] for c in cands] == ["돼지고기김치찌개", "일반김밥", "쌀밥"] and cands[0]["code"] == "04019001"
    probs = [c["confidence"] for c in cands]
    assert probs == sorted(probs, reverse=True) and sum(probs) <= 1.0001 and probs[0] > 0.6


def test_vision_top_k_and_validation(model_cache):
    with TestClient(app) as client:
        one = client.post("/ai/vision", files={"image": ("a.jpg", _jpeg(), "image/jpeg")}, data={"top_k": "1"})
        assert one.status_code == 200 and len(one.json()["candidates"]) == 1
        five = client.post("/ai/vision", files={"image": ("a.jpg", _jpeg(), "image/jpeg")}, data={"top_k": "5"})
        assert five.status_code == 400
        text = client.post("/ai/vision", files={"image": ("a.txt", b"hello", "text/plain")})
        assert text.status_code == 400 and "열 수 없습니다" in text.json()["detail"]
        empty = client.post("/ai/vision", files={"image": ("a.jpg", b"", "image/jpeg")})
        assert empty.status_code == 400


def test_vision_rejects_extreme_dimensions_and_oversize(model_cache):
    """1×N 극단 비율·너무 작은 이미지·10MB 초과는 400이고, 서버가 리사이즈를 시도하지 않는다(리뷰 B F1)."""
    with TestClient(app) as client:
        thin = client.post("/ai/vision", files={"image": ("t.png", _png((1, 20000)), "image/png")})
        assert thin.status_code == 400 and ("비율" in thin.json()["detail"] or "작습니다" in thin.json()["detail"])
        wide = client.post("/ai/vision", files={"image": ("w.png", _png((400, 40)), "image/png")})
        assert wide.status_code == 400 and "비율" in wide.json()["detail"]
        tiny = client.post("/ai/vision", files={"image": ("s.png", _png((16, 16)), "image/png")})
        assert tiny.status_code == 400 and "작습니다" in tiny.json()["detail"]
        big = client.post("/ai/vision", files={"image": ("b.jpg", b"\xff\xd8" + b"0" * (10 * 1024 * 1024), "image/jpeg")})
        assert big.status_code == 400 and "10MB" in big.json()["detail"]
    assert vision_service.check_dimensions(3000, 4000) is None


def test_vision_503_when_classes_mismatch_model(tmp_path: Path, monkeypatch):
    """classes.json 항목 수가 ONNX 출력 수와 다르거나 음식 이름이 겹치면 기동 때 잡아 503 사유로 둔다(리뷰 A F3·B F4·F5, MR !67 리뷰)."""
    cache = tmp_path / "model-cache"
    current = cache / "nyamnyam-vision" / "current"
    shutil.copytree(FIXTURE, current)
    classes = json.loads((FIXTURE / "classes.json").read_text(encoding="utf-8"))
    (current / "classes.json").write_text(json.dumps(classes[:3], ensure_ascii=False), encoding="utf-8")
    (cache / "nyamnyam-vision" / "meta.json").write_text(json.dumps({"name": "nyamnyam-vision", "version": "2", "stage": "Staging"}), encoding="utf-8")
    monkeypatch.setenv("MODEL_CACHE_DIR", str(cache))
    with TestClient(app) as client:
        r = client.post("/ai/vision", files={"image": ("a.jpg", _jpeg(), "image/jpeg")})
    assert r.status_code == 503 and "열지 못했습니다" in r.json()["detail"]

    classes[2]["name"] = classes[1]["name"]  # 후보 이름이 반복되면 응답 계약을 지킬 수 없다
    (current / "classes.json").write_text(json.dumps(classes, ensure_ascii=False), encoding="utf-8")
    with TestClient(app) as client:
        r = client.post("/ai/vision", files={"image": ("a.jpg", _jpeg(), "image/jpeg")})
    assert r.status_code == 503 and "열지 못했습니다" in r.json()["detail"]


def test_vision_503_when_artifacts_incomplete(tmp_path: Path, monkeypatch):
    cache = tmp_path / "model-cache"
    current = cache / "nyamnyam-vision" / "current"
    current.mkdir(parents=True)
    shutil.copy(FIXTURE / "model.onnx", current / "model.onnx")  # classes.json·preprocess.json 없음
    (cache / "nyamnyam-vision" / "meta.json").write_text(json.dumps({"name": "nyamnyam-vision", "version": "1", "stage": "Staging"}), encoding="utf-8")
    monkeypatch.setenv("MODEL_CACHE_DIR", str(cache))
    with TestClient(app) as client:
        vision_model = client.get("/ai/health").json()["vision_model"]
        r = client.post("/ai/vision", files={"image": ("a.jpg", _jpeg(), "image/jpeg")})
    assert r.status_code == 503 and "classes.json" in r.json()["detail"]
    # 모델 버전은 찾았지만 파일이 불완전하다. 운영에서 이 상태를 health로 알아챌 수 있어야 한다(MR !67 리뷰)
    assert vision_model["loaded"] is True and vision_model["ready"] is False


def test_openapi_has_vision_response_schema():
    schema = app.openapi()
    op = schema["paths"]["/ai/vision"]["post"]
    assert "200" in op["responses"] and "503" in op["responses"]
    assert "VisionResponse" in schema["components"]["schemas"] and "VisionCandidate" in schema["components"]["schemas"]
