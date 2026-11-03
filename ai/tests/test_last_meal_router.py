from fastapi.testclient import TestClient
import pytest

from app.main import app
from app.services import claude_service

client = TestClient(app)


def _request(**overrides):
    body = {
        "deficient_nutrients": ["PROTEIN"],
        "kcal_min": 200,
        "kcal_max": 600,
        "health_goal": "LOSE",
        "candidates": [
            {
                "food_id": food_id,
                "name": name,
                "kcal_per_100g": 165,
                "carbohydrate_g_per_100g": 0,
                "protein_g_per_100g": 31,
                "fat_g_per_100g": 3.6,
                "serving_grams": 150,
            }
            for food_id, name in [(17, "닭가슴살"), (29, "두부")]
        ],
    }
    body.update(overrides)
    return body


def test_mock_picks_first_candidate(monkeypatch):  # T1
    async def forbidden(*args, **kwargs):
        pytest.fail("mock 모드에서 Claude를 호출했습니다.")

    monkeypatch.setattr(claude_service, "call_claude", forbidden)
    response = client.post("/ai/last-meal", json=_request())
    assert response.status_code == 200
    assert response.json() == {
        "food_id": 17,
        "grams": 150,
        "reason": "부족한 단백질을 챙길 수 있도록 이 음식을 추천해요.",
        "model": "mock-last-meal",
    }


@pytest.mark.parametrize("serving_grams", [None, 0, 5001])
def test_mock_defaults_100g(serving_grams):  # T2
    body = _request(deficient_nutrients=[])
    body["candidates"][0]["serving_grams"] = serving_grams
    response = client.post("/ai/last-meal", json=body)
    assert response.status_code == 200
    assert response.json()["grams"] == 100


@pytest.mark.parametrize("count", [0, 51])
def test_rejects_empty_candidates(count):  # T3
    candidates = [_request()["candidates"][0]] * count
    response = client.post("/ai/last-meal", json=_request(candidates=candidates))
    assert response.status_code == 422


@pytest.mark.parametrize("minimum,maximum", [(601, 600), (-1, 600), (0, -1)])
def test_rejects_bad_kcal_range(minimum, maximum):  # T4
    response = client.post("/ai/last-meal", json=_request(kcal_min=minimum, kcal_max=maximum))
    assert response.status_code == 422
