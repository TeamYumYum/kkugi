"""LLM_PROVIDER=xai: Grok over the same OpenAI-compatible Chat Completions call (S15P31E101-822)."""
import asyncio
import json
import logging

import httpx
import pytest

from app.server_config import load_settings
from app.services import claude_service
from app.services.routine_recommendation_service import _model_name

SECRET = "synthetic-xai-key"


def _xai_env(monkeypatch, key=SECRET):
    monkeypatch.setenv("CLAUDE_MOCK", "false")
    monkeypatch.setenv("LLM_PROVIDER", "xai")
    for name in ("XAI_BASE_URL", "XAI_MODEL", "OPENAI_API_KEY", "OPENAI_BASE_URL", "OPENAI_MODEL"):
        monkeypatch.delenv(name, raising=False)
    if key is None:
        monkeypatch.delenv("XAI_API_KEY", raising=False)
    else:
        monkeypatch.setenv("XAI_API_KEY", key)


def _reply(**extra):
    return httpx.Response(200, json={"choices": [{"message": {"role": "assistant", "content": "답"},
                                                  "finish_reason": "stop"}],
                                     "usage": {"prompt_tokens": 1000, "completion_tokens": 200}, **extra})


def _fail(_):
    raise AssertionError("외부 호출이 일어나면 안 된다")


def test_defaults_and_key_hidden(monkeypatch):
    _xai_env(monkeypatch)
    settings = load_settings()
    assert settings.llm_provider == "xai"
    assert settings.xai_base_url == "https://api.x.ai"
    assert settings.xai_model == "grok-4.20-0309-non-reasoning"
    assert SECRET not in repr(settings)


@pytest.mark.parametrize("base", ["https://api.x.ai", "https://api.x.ai/", "https://api.x.ai/v1", "https://api.x.ai/v1/"])
def test_request_shape_contains_only_supported_fields(monkeypatch, base):
    _xai_env(monkeypatch)
    monkeypatch.setenv("XAI_BASE_URL", base)
    seen = []

    def handler(request):
        seen.append((str(request.url), request.headers["authorization"], json.loads(request.content)))
        return _reply()

    metadata = []
    text = asyncio.run(claude_service.call_claude("질문", system="시스템", max_tokens=850,
                                                  on_metadata=metadata.append, transport=httpx.MockTransport(handler)))
    assert text == "답"
    url, auth, body = seen[0]
    assert len(seen) == 1
    assert url == "https://api.x.ai/v1/chat/completions"
    assert auth == f"Bearer {SECRET}"
    # Grok reasoning models reject presence/frequency penalties and stop; reasoning_effort support varies.
    assert set(body) == {"model", "max_completion_tokens", "messages"}
    assert body["model"] == "grok-4.20-0309-non-reasoning"
    assert body["max_completion_tokens"] == 850
    assert body["messages"] == [{"role": "system", "content": "시스템"}, {"role": "user", "content": "질문"}]
    assert metadata[0].stop_reason == "stop" and metadata[0].model == "grok-4.20-0309-non-reasoning"


def test_model_override_and_cost_log(monkeypatch, caplog):
    _xai_env(monkeypatch)
    monkeypatch.setenv("XAI_MODEL", "grok-4.3")
    sent = []

    def handler(request):
        sent.append(json.loads(request.content)["model"])
        return _reply()

    with caplog.at_level(logging.INFO, logger="ai.claude"):
        asyncio.run(claude_service.call_claude("질문", transport=httpx.MockTransport(handler)))
    payload = json.loads(caplog.records[-1].getMessage())
    assert sent == ["grok-4.3"]
    assert payload["provider"] == "xai" and payload["model"] == "grok-4.3"
    assert payload["cost_usd"] == round(1000 / 1e6 * 1.25 + 200 / 1e6 * 2.50, 6)
    assert SECRET not in caplog.text


def test_missing_key_fails_before_network(monkeypatch):
    _xai_env(monkeypatch, key=None)
    with pytest.raises(claude_service.ClaudeConfigError, match="XAI_API_KEY"):
        asyncio.run(claude_service.call_claude("질문", transport=httpx.MockTransport(_fail)))


def test_openai_key_is_not_sent_to_xai(monkeypatch):
    _xai_env(monkeypatch)
    monkeypatch.setenv("OPENAI_API_KEY", "synthetic-openai-key")
    seen = []

    def handler(request):
        seen.append(request.headers["authorization"])
        return _reply()

    asyncio.run(claude_service.call_claude("질문", transport=httpx.MockTransport(handler)))
    assert seen == [f"Bearer {SECRET}"]


def test_error_log_does_not_include_key(monkeypatch, caplog):
    _xai_env(monkeypatch)
    with caplog.at_level(logging.INFO, logger="ai.claude"), pytest.raises(httpx.HTTPStatusError):
        asyncio.run(claude_service.call_claude("질문", transport=httpx.MockTransport(
            lambda _: httpx.Response(429, json={"error": "rate"}))))
    assert json.loads(caplog.records[-1].getMessage())["provider"] == "xai"
    assert SECRET not in caplog.text


def test_vision_not_supported(monkeypatch):
    _xai_env(monkeypatch)
    with pytest.raises(claude_service.ClaudeConfigError, match="xai"):
        asyncio.run(claude_service.call_claude_vision("aW1n", "image/png", "음식", transport=httpx.MockTransport(_fail)))


def test_mock_mode_never_calls_xai(monkeypatch):
    _xai_env(monkeypatch)
    monkeypatch.setenv("CLAUDE_MOCK", "true")
    assert asyncio.run(claude_service.call_claude("질문", transport=httpx.MockTransport(_fail))) == claude_service.MOCK_RESPONSE


def test_routine_model_name_follows_xai(monkeypatch):
    _xai_env(monkeypatch)
    assert _model_name(load_settings()) == "grok-4.20-0309-non-reasoning"


@pytest.mark.parametrize("model", ["grok-4.20-0309-non-reasoning", "grok-4.20-0309-reasoning", "grok-4.3",
                                   "grok-4.5", "grok-4.6", "grok-4.7"])
def test_grok_prices_registered(model):
    assert model in claude_service._PRICING_USD_PER_1M
