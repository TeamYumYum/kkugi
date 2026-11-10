from fastapi.testclient import TestClient
import pytest

from app.main import app
from app.services import claude_service

client = TestClient(app)


def _option(option_id, foods):
    return {"option_id": option_id, "kcal": 520, "foods": foods}


def _request(**overrides):
    body = {
        "health_goal": "LOSE",
        "deficient_nutrients": ["PROTEIN"],
        "light_dinner": False,
        "options": [
            _option("1", [{"name": "쌀밥", "grams": 210, "count": None}, {"name": "닭가슴살 구이", "grams": 200, "count": None}]),
            _option("2", [{"name": "소고기 국밥", "grams": 525, "count": None}]),
        ],
    }
    body.update(overrides)
    return body


def test_mock_picks_first_option(monkeypatch):  # T11
    async def forbidden(*args, **kwargs):
        pytest.fail("mock 모드에서 Claude를 호출했습니다.")

    monkeypatch.setattr(claude_service, "call_claude", forbidden)
    response = client.post("/ai/last-meal", json=_request())
    assert response.status_code == 200
    assert response.json() == {"option_id": "1", "model": "mock-last-meal"}


@pytest.mark.parametrize("count", [0, 11])
def test_rejects_option_count_out_of_range(count):  # T11
    options = [_option(str(i), [{"name": "비빔밥", "grams": 500}]) for i in range(count)]
    response = client.post("/ai/last-meal", json=_request(options=options))
    assert response.status_code == 422


def test_rejects_duplicate_option_ids():  # T11
    options = [_option("1", [{"name": "비빔밥", "grams": 500}])] * 2
    response = client.post("/ai/last-meal", json=_request(options=options))
    assert response.status_code == 422


@pytest.mark.parametrize(
    "food",
    [{"name": "", "grams": 100}, {"name": "달걀", "grams": 0}, {"name": "달걀", "grams": 100, "count": 0}],
)
def test_rejects_invalid_food(food):  # T11
    response = client.post("/ai/last-meal", json=_request(options=[_option("1", [food])]))
    assert response.status_code == 422


def test_rejects_old_candidate_contract():  # T11: 이전 계약(candidates)은 받지 않는다
    response = client.post("/ai/last-meal", json=_request(candidates=[]))
    assert response.status_code == 422
