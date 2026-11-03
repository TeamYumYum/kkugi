import asyncio
import json

from fastapi.testclient import TestClient
import pytest

from app.config import load_settings
from app.main import app
from app.routers.last_meal import FAILURE_DETAIL
from app.schemas.last_meal import LastMealRequest
from app.services import claude_service, last_meal_service

client = TestClient(app)


def _request():
    return {
        "deficient_nutrients": ["CARBOHYDRATE", "PROTEIN", "FAT"],
        "kcal_min": 217,
        "kcal_max": 613,
        "health_goal": "GAIN",
        "candidates": [{
            "food_id": 137,
            "name": "두부",
            "kcal_per_100g": 80,
            "carbohydrate_g_per_100g": 2,
            "protein_g_per_100g": 8,
            "fat_g_per_100g": 4,
            "serving_grams": None,
        }],
    }


@pytest.fixture
def live(monkeypatch):
    monkeypatch.setenv("CLAUDE_MOCK", "false")
    monkeypatch.setenv("GMS_API_KEY", "test-key")
    monkeypatch.setenv("GMS_BASE_URL", "http://gms.invalid")
    monkeypatch.setenv("CLAUDE_MODEL", "test-last-meal-model")


def _fake_claude(monkeypatch, raw):
    calls = []

    async def fake(prompt, **kwargs):
        calls.append((prompt, kwargs))
        return raw

    monkeypatch.setattr(claude_service, "call_claude", fake)
    return calls


def _reply(**overrides):
    body = {"food_id": 137, "grams": 200, "reason": "부족한 영양소를 챙겨 봐요."}
    body.update(overrides)
    return json.dumps(body, ensure_ascii=False)


def test_llm_parses_json(live, monkeypatch):  # T5
    calls = _fake_claude(monkeypatch, f"```json\n{_reply()}\n```")
    request = LastMealRequest.model_validate(_request())
    suggestion = asyncio.run(last_meal_service.LlmLastMealRecommender(load_settings()).recommend(request))
    assert suggestion.model_dump() == {
        "food_id": 137,
        "grams": 200,
        "reason": "부족한 영양소를 챙겨 봐요.",
        "model": "test-last-meal-model",
    }
    assert len(calls) == 1
    assert calls[0][1]["settings"].claude_model == suggestion.model


def test_llm_rejects_unknown_food(live, monkeypatch):  # T6
    _fake_claude(monkeypatch, _reply(food_id=999))
    response = client.post("/ai/last-meal", json=_request())
    assert response.status_code == 502
    assert response.json() == {"detail": FAILURE_DETAIL}


@pytest.mark.parametrize("overrides", [{"grams": 0}, {"grams": 5001}, {"reason": "가" * 201}])
def test_llm_rejects_bad_grams_or_reason(live, monkeypatch, overrides):  # T7
    _fake_claude(monkeypatch, _reply(**overrides))
    response = client.post("/ai/last-meal", json=_request())
    assert response.status_code == 502
    assert response.json() == {"detail": FAILURE_DETAIL}


def test_llm_rejects_non_json(live, monkeypatch):  # T8
    _fake_claude(monkeypatch, "secret-response: JSON이 아닙니다.")
    response = client.post("/ai/last-meal", json=_request())
    assert response.status_code == 502
    assert response.json() == {"detail": FAILURE_DETAIL}
    assert "secret-response" not in response.text


def test_prompt_contains_inputs(live, monkeypatch):  # T9
    calls = _fake_claude(monkeypatch, _reply())
    request = LastMealRequest.model_validate(_request())
    asyncio.run(last_meal_service.LlmLastMealRecommender(load_settings()).recommend(request))
    prompt = calls[0][0]
    assert json.dumps(request.model_dump(), ensure_ascii=False) in prompt
    assert "후보 목록 안에서 음식 하나만" in prompt
    assert "JSON만 출력" in prompt
    assert "한국어 한두 문장" in prompt
    assert "200자 이하" in prompt
    assert "숫자 근거는 적지 않는다" in prompt
    assert "감량·유지·증량 목표를 고려한다" in prompt


def test_selects_impl_by_mock_flag(monkeypatch):  # T10
    monkeypatch.setenv("CLAUDE_MOCK", "true")
    assert isinstance(last_meal_service.get_recommender(), last_meal_service.MockLastMealRecommender)
    monkeypatch.setenv("CLAUDE_MOCK", "false")
    monkeypatch.setenv("GMS_API_KEY", "test-key")
    monkeypatch.setenv("GMS_BASE_URL", "http://gms.invalid")
    assert isinstance(last_meal_service.get_recommender(), last_meal_service.LlmLastMealRecommender)
