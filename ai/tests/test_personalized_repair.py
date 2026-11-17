"""A draft that disagrees with its evidence gets exactly one repair (S15P31E101-768)."""
import asyncio
from collections import namedtuple
import json
import logging
from uuid import uuid4

from fastapi.testclient import TestClient
import pytest

from app.main import app
from app.rag_chat import personalized_generation as generation

QUESTION = "오늘 내 식단을 평가해 줘. 단백질은 운동선수 섭취 기준으로 해석해 줘."
SOURCE = "운동선수의 하루 단백질 섭취 범위는 체중 1kg당 1.2~2.0g이다."
HIT = dict(id="c1", doc_id="d1", version="v1", source_url="https://example.org/1", text=SOURCE, title="단백질")
OK = dict(status="answered", text="오늘 단백질은 55g이에요. 운동선수 기준은 체중을 알아야 비교할 수 있어요.", refs=[])


def model(monkeypatch, *drafts, hits=(HIT,)):
    """Each call returns the next draft; a str is sent as is (malformed output)."""
    calls = []
    monkeypatch.setattr(generation.claude_service, "is_mock", lambda: False)
    monkeypatch.setattr(generation, "retrieve_evidence", lambda question: list(hits))

    async def generate(prompt, *, system, max_tokens, on_metadata):
        calls.append(dict(prompt=json.loads(prompt), system=system))
        on_metadata(namedtuple("Metadata", "stop_reason")("stop"))
        draft = drafts[len(calls) - 1]
        return draft if isinstance(draft, str) else json.dumps(draft, ensure_ascii=False)
    monkeypatch.setattr(generation.claude_service, "call_claude", generate)
    return calls


def post(question=QUESTION, timeout="10000", **context):
    body = dict(question=question, route=dict(diet=True, workout=False, period="today", clarify=False),
                context=dict(dict(mealCount=2, loggedDays=1, proteinG=55), **context))
    return TestClient(app).post("/ai/chat/v2", json=body, headers={
        "X-Request-Id": str(uuid4()), "X-Request-Timeout-Ms": timeout})


def frames(response):
    return [json.loads(line[6:]) for line in response.text.splitlines() if line.startswith("data: ")]


def test_unsupported_number_is_repaired_once(monkeypatch):
    first = dict(status="answered", text="체중 60kg이라면 72~120g이 필요해요. 오늘 단백질은 55g이에요.", refs=[])
    calls = model(monkeypatch, first, OK)
    response = post()
    answer, done = frames(response)
    assert response.status_code == 200 and answer["text"] == OK["text"] and done["status"] == "answered"
    assert len(calls) == 2
    repair = calls[1]
    assert repair["system"] == generation.REPAIR_SYSTEM
    assert repair["prompt"]["draft"] == first
    assert set(repair["prompt"]["problem"]["values"]) >= {"72g", "120g"}
    # The repair sees the same evidence as the first draft; nothing is retrieved again.
    assert repair["prompt"]["sources"] == calls[0]["prompt"]["sources"]


def test_repair_can_ground_number_with_quote(monkeypatch):
    text = "운동선수 기준은 체중 1kg당 1.2~2.0g이에요. 오늘 단백질은 55g이에요."
    model(monkeypatch, dict(status="answered", text=text, refs=[]),
          dict(status="answered", text=text, refs=[SOURCE]))
    response = post()
    answer, _ = frames(response)
    assert response.status_code == 200 and [c["quote"] for c in answer["citations"]] == [SOURCE]


def test_failed_repair_is_not_retried_again(monkeypatch):
    bad = dict(status="answered", text="오늘 단백질은 90g이 필요해요.", refs=[])
    calls = model(monkeypatch, bad, bad, bad)
    response = post()
    assert response.status_code == 502 and response.json()["code"] == "ANSWER_VALIDATION_FAILED"
    assert len(calls) == 2


def test_non_repairable_rejection_is_not_repaired(monkeypatch):
    calls = model(monkeypatch, "{not json", OK)
    response = post()
    assert response.status_code == 502 and response.json()["code"] == "ANSWER_VALIDATION_FAILED"
    assert len(calls) == 1


@pytest.mark.parametrize(("first", "hits"), [
    (dict(status="answered", text="오늘 두 끼를 먹었어요.", refs=[]), (HIT,)),
    (dict(status="answered", text="첨가당은 총당류에 포함되지 않아요.", refs=["첨가당은 총당류에 포함된다."]),
     (dict(HIT, text="첨가당은 총당류에 포함된다."),)),
], ids=["account-quantity", "contradiction"])
def test_account_quantity_and_contradiction_are_repairable(monkeypatch, first, hits):
    calls = model(monkeypatch, first, OK, hits=hits)
    response = post(mealCount=3)
    assert response.status_code == 200 and frames(response)[0]["text"] == OK["text"]
    assert len(calls) == 2


def test_rejection_reason_is_logged_without_content(monkeypatch, caplog):
    bad = dict(status="answered", text="오늘 단백질은 90g이 필요해요.", refs=[])
    model(monkeypatch, bad, bad)
    with caplog.at_level(logging.INFO, logger="ai.personal_chat"):
        post()
    records = [json.loads(r.getMessage()) for r in caplog.records if r.name == "ai.personal_chat"]
    assert [(r["reason"], r["attempt"], r["repairable"]) for r in records] == [
        ("unsupported number or unit", 1, True), ("unsupported number or unit", 2, True)]
    logged = " ".join(r.getMessage() for r in caplog.records if r.name == "ai.personal_chat")
    assert "90" not in logged and "단백질" not in logged


def test_parser_error_is_logged_by_type_only(monkeypatch, caplog):
    model(monkeypatch, json.dumps(dict(status="answered", text="비밀 본문", refs=[], extra=1), ensure_ascii=False))
    with caplog.at_level(logging.INFO, logger="ai.personal_chat"):
        post()
    logged = " ".join(r.getMessage() for r in caplog.records if r.name == "ai.personal_chat")
    assert "ValidationError" in logged and "비밀" not in logged


def test_repair_timeout_is_chat_timeout(monkeypatch):
    first = dict(status="answered", text="오늘 단백질은 90g이 필요해요.", refs=[])
    calls = model(monkeypatch, first)
    original = generation.claude_service.call_claude

    async def slow_repair(prompt, **kw):
        if calls:
            await asyncio.sleep(10)
        return await original(prompt, **kw)
    monkeypatch.setattr(generation.claude_service, "call_claude", slow_repair)
    response = post(timeout="500")
    assert response.status_code == 504 and response.json()["code"] == "CHAT_TIMEOUT"
