"""`POST /ai/plan/weekly-adjust` 계약(S15P31E101-496 플랜 3장 T12-T13)."""

from __future__ import annotations

from datetime import date, timedelta

from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)
D0 = date(2026, 10, 19)


def _body(**overrides) -> dict:
    body = {
        "estimate": {"tdeeKcal": 2000.0, "variance": 90000.0},
        "previousTargetKcal": 1668.0,
        "profile": {"gender": "FEMALE", "heightCm": 160.0, "weightKg": 60.0, "healthGoal": "LOSE"},
        "intakes": [{"date": (D0 + timedelta(days=i)).isoformat(), "kcal": 2200, "mealCount": 3} for i in range(14)],
        "weights": [{"date": (D0 + timedelta(days=2 * i)).isoformat(), "kg": 60.4 - 0.04 * i} for i in range(7)],
    }
    body.update(overrides)
    return body


def test_정상_요청은_200과_결과를_준다():
    res = client.post("/ai/plan/weekly-adjust", json=_body())
    assert res.status_code == 200
    data = res.json()
    assert data["outcome"] == "ADJUSTED"
    assert set(data) == {"outcome", "targetKcal", "estimate", "basis"}
    assert set(data["estimate"]) == {"tdeeKcal", "variance"}
    assert data["basis"]["loggedDays"] == 14
    assert data["basis"]["weighIns"] == 7
    assert data["basis"]["recommendedKcal"] == data["targetKcal"]


def test_모르는_필드나_범위_밖_값은_422():
    assert client.post("/ai/plan/weekly-adjust", json=_body(extra=1)).status_code == 422
    bad = _body()
    bad["profile"]["weightKg"] = 0
    assert client.post("/ai/plan/weekly-adjust", json=bad).status_code == 422


def test_예전_plan_스텁은_더_이상_501이_아니다():
    assert client.post("/ai/plan").status_code != 501


def test_오류_본문에_입력값을_담지_않는다():
    # 리뷰 U3: 건강 정보가 오류 본문에 남지 않고, NaN도 500이 아니라 422다
    bad = _body()
    bad["profile"]["weightKg"] = 0
    res = client.post("/ai/plan/weekly-adjust", json=bad)
    assert res.status_code == 422
    assert all("input" not in e for e in res.json()["detail"])
    nan = client.post("/ai/plan/weekly-adjust", content=b'{"previousTargetKcal": NaN}',
                      headers={"content-type": "application/json"})
    assert nan.status_code == 422


def test_같은_날짜가_두_번이면_422():
    # 리뷰 U4
    body = _body()
    body["weights"].append(dict(body["weights"][0]))
    assert client.post("/ai/plan/weekly-adjust", json=body).status_code == 422
