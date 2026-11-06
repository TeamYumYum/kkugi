import asyncio
import copy
import json
from dataclasses import replace

import httpx
import pytest

from app.config import load_settings
from app.services import openai_service as api
from app.services.rag_evidence import Evidence


@pytest.fixture
def evidence():
    return (Evidence("chunk1", "D01", "한 제공량의 열량은 그 양에서 얻는 에너지입니다.", "공개 요약",
        "https://example.invalid/source", "doc-hash", "source-hash", "v1", 0, 30, 1.0),)


def response(evidence):
    text = json.dumps(dict(status="answered", claims=[dict(text="열량은 에너지를 뜻합니다.",
        citation_ids=[evidence[0].id])], clarification=""), ensure_ascii=False)
    return dict(model=api.MODEL, status="completed", service_tier="default", error=None,
        incomplete_details=None, usage=dict(input_tokens=20, output_tokens=30, total_tokens=50),
        output=[dict(type="message", role="assistant", status="completed",
            content=[dict(type="output_text", text=text, annotations=[])])])


def test_count_and_generation_share_input_and_explicit_limits(evidence):
    req = api.prepare("열량은 무엇인가요?", evidence)
    seen = []

    def handler(r):
        seen.append((r.url, json.loads(r.content), r.headers["authorization"]))
        return httpx.Response(200, json=(dict(object="response.input_tokens", input_tokens=20)
            if r.url.path.endswith("input_tokens") else response(evidence)))

    settings = replace(load_settings(), openai_api_key="synthetic-key", openai_model=api.MODEL)
    client = api.Client(settings, transport=httpx.MockTransport(handler))
    assert asyncio.run(client.count(req)) == 20
    body = asyncio.run(client.create(req))
    assert api.usage(body)["cost_upper_usd"] == "0.00015"
    assert api.decode_result(body, evidence).status == "answered"
    assert seen[0][0].host == seen[1][0].host == "api.openai.com"
    assert {k: seen[1][1][k] for k in req.common} == seen[0][1]
    assert seen[1][1]["store"] is False and seen[1][1]["max_output_tokens"] == 800
    assert seen[1][1]["reasoning"] == {"effort": "none"}
    assert "tools" not in seen[1][1] and all(s[2] == "Bearer synthetic-key" for s in seen)
    assert set(json.loads(req.prompt)["evidence"][0]) == {"id", "text"}


def test_key_does_not_enable_live_and_wrong_model_is_rejected():
    settings = replace(load_settings(), openai_api_key="synthetic-key", openai_model=api.MODEL)
    with pytest.raises(api.OpenAIError, match="live_not_authorized"):
        api.Client(settings)
    with pytest.raises(api.OpenAIError, match="configuration"):
        api.Client(replace(settings, openai_model="other"), transport=httpx.MockTransport(lambda r: None))


@pytest.mark.parametrize("count", [None, True, -1, 6001, "10", 1.5])
def test_invalid_count_never_becomes_valid_input(evidence, count):
    s = replace(load_settings(), openai_api_key="test", openai_model=api.MODEL)
    c = api.Client(s, transport=httpx.MockTransport(lambda r: httpx.Response(200,
        json=dict(object="response.input_tokens", input_tokens=count))))
    with pytest.raises(api.OpenAIError, match="input_token_count"):
        asyncio.run(c.count(api.prepare("질문", evidence)))


@pytest.mark.parametrize("field,value", [("model", "other"), ("service_tier", "priority"),
    ("usage", None), ("usage", dict(input_tokens=True, output_tokens=1, total_tokens=2)),
    ("usage", dict(input_tokens=20, output_tokens=801, total_tokens=821)),
    ("usage", dict(input_tokens=20, output_tokens=1, total_tokens=20)),
    ("usage", dict(input_tokens=20, output_tokens=1, total_tokens=21, output_tokens_details=None)),
    ("usage", dict(input_tokens=20, output_tokens=1, total_tokens=21, output_tokens_details=dict(reasoning_tokens=1)))])
def test_missing_or_unapproved_usage_stays_unsettled(evidence, field, value):
    body = response(evidence)
    body[field] = value
    with pytest.raises(api.OpenAIError):
        api.usage(body)


@pytest.mark.parametrize("kind", ["truncated", "fake_id", "url", "json", "deep", "refusal", "annotation"])
def test_invalid_output_is_not_an_answer(evidence, kind):
    b = response(evidence)
    block = b["output"][0]["content"][0]
    if kind == "truncated": b["status"] = "incomplete"
    elif kind == "fake_id": block["text"] = block["text"].replace("chunk1", "unretrieved")
    elif kind == "url": block["text"] = block["text"].replace("열량은 에너지를 뜻합니다.", "https://invented.invalid")
    elif kind == "json": block["text"] = "not-json"
    elif kind == "deep": block["text"] = "[" * 7000 + "]" * 7000
    elif kind == "refusal": block["type"] = "refusal"
    else: block["annotations"] = [{"url": "https://invented.invalid"}]
    with pytest.raises(api.OpenAIError):
        api.decode_result(b, evidence)


def test_http_failure_redacts_provider_diagnostics(evidence):
    s = replace(load_settings(), openai_api_key="must-never-appear", openai_model=api.MODEL)
    c = api.Client(s, transport=httpx.MockTransport(lambda r: httpx.Response(401,
        json=dict(error="must-never-appear"))))
    with pytest.raises(api.OpenAIError) as result:
        asyncio.run(c.count(api.prepare("질문", evidence)))
    assert str(result.value) == "provider_http_error"


@pytest.mark.parametrize("kind", ["duplicate", "oversize", "nan", "question"])
def test_invalid_input_rejected_before_transport(evidence, kind):
    e, q = evidence, "질문"
    if kind == "duplicate": e = (e[0], e[0])
    elif kind == "oversize": e = (replace(e[0], text="가" * 181),)
    elif kind == "nan": e = (replace(e[0], score=float("nan")),)
    else: q = "가" * 1001
    with pytest.raises(ValueError):
        api.prepare(q, e)
