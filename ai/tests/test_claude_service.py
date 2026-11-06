import asyncio
import json
import logging
from dataclasses import replace

import httpx
import pytest

from app.server_config import load_settings
from app.services import claude_service


def test_optional_system_and_metadata_preserve_string_return(monkeypatch):
    settings = replace(load_settings(), claude_mock=False, gms_api_key='test-key',
                       gms_base_url='https://example.invalid')
    seen, metadata = [], []

    def handle(request):
        seen.append(json.loads(request.content))
        return httpx.Response(200, json={'content': [{'type': 'text', 'text': '답'}],
            'usage': {'input_tokens': 11, 'output_tokens': 7}, 'stop_reason': 'end_turn'})

    result = asyncio.run(claude_service.call_claude('질문', system='시스템', settings=settings,
        on_metadata=metadata.append, transport=httpx.MockTransport(handle)))
    assert result == '답' and seen[0]['system'] == '시스템'
    assert metadata[0].input_tokens == 11 and metadata[0].output_tokens == 7
    assert not metadata[0].mock and metadata[0].stop_reason == 'end_turn'
    asyncio.run(claude_service.call_claude('질문', settings=settings, transport=httpx.MockTransport(handle)))
    assert 'system' not in seen[1]


def test_openai_system_and_truncation_observer(monkeypatch):
    _openai_env(monkeypatch)
    observations = []

    def respond(request):
        assert json.loads(request.content)["messages"] == [
            {"role": "system", "content": "지침"}, {"role": "user", "content": "질문"}
        ]
        return httpx.Response(200, json={
            "choices": [{"message": {"content": "일부"}, "finish_reason": "length"}],
            "usage": {"prompt_tokens": 13, "completion_tokens": 4},
        })

    result = asyncio.run(claude_service.call_claude(
        "질문", system="지침", on_metadata=observations.append, transport=httpx.MockTransport(respond)
    ))
    assert result == "일부"
    assert observations == [claude_service.CallMetadata("gpt-4.1-mini", False, 13, 4, "max_tokens")]


def test_metadata_on_mock_does_not_invent_token_usage():
    metadata = []
    result = asyncio.run(claude_service.call_claude('질문', on_metadata=metadata.append))
    assert result == claude_service.MOCK_RESPONSE and metadata[0].mock
    assert metadata[0].input_tokens is None and metadata[0].output_tokens is None


def test_mock_mode_returns_canned_text_without_network():
    def fail(_: httpx.Request) -> httpx.Response:
        raise AssertionError("mock 모드에서 외부 호출이 일어났다")

    result = asyncio.run(
        claude_service.call_claude("안녕", transport=httpx.MockTransport(fail))
    )

    assert result == claude_service.MOCK_RESPONSE


def test_live_mode_without_key_fails_clearly(monkeypatch):
    monkeypatch.setenv("CLAUDE_MOCK", "false")

    with pytest.raises(claude_service.ClaudeConfigError, match="GMS_API_KEY"):
        asyncio.run(claude_service.call_claude("안녕"))


def test_live_mode_sends_messages_request(monkeypatch):
    monkeypatch.setenv("CLAUDE_MOCK", "false")
    monkeypatch.setenv("GMS_API_KEY", "test-key")
    monkeypatch.setenv("GMS_BASE_URL", "https://gms.example.invalid")
    seen: dict = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["path"] = request.url.path
        seen["key"] = request.headers["x-api-key"]
        return httpx.Response(200, json={"content": [{"type": "text", "text": "실제 응답"}]})

    result = asyncio.run(
        claude_service.call_claude(
            "안녕", settings=load_settings(), transport=httpx.MockTransport(handler)
        )
    )

    assert result == "실제 응답"
    assert seen == {"path": "/v1/messages", "key": "test-key"}


def _live_env(monkeypatch):
    monkeypatch.setenv("CLAUDE_MOCK", "false")
    monkeypatch.setenv("GMS_API_KEY", "test-key")
    monkeypatch.setenv("GMS_BASE_URL", "https://gms.example.invalid")


def test_vision_mock_mode_returns_parseable_json_without_network():
    def fail(_: httpx.Request) -> httpx.Response:
        raise AssertionError("mock 모드에서 외부 호출이 일어났다")

    result = asyncio.run(
        claude_service.call_claude_vision(
            "aW1n", "image/jpeg", "음식을 찾아줘", transport=httpx.MockTransport(fail)
        )
    )

    assert json.loads(result)["detected_items"]


def test_vision_live_mode_sends_image_and_prompt(monkeypatch):
    _live_env(monkeypatch)
    seen: dict = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["body"] = json.loads(request.content)
        return httpx.Response(200, json={"content": [{"type": "text", "text": "{}"}]})

    result = asyncio.run(
        claude_service.call_claude_vision(
            "aW1n", "image/png", "음식을 찾아줘", transport=httpx.MockTransport(handler)
        )
    )

    assert result == "{}"
    image, text = seen["body"]["messages"][0]["content"]
    assert image["source"] == {"type": "base64", "media_type": "image/png", "data": "aW1n"}
    assert text == {"type": "text", "text": "음식을 찾아줘"}
    assert seen["body"]["model"] == "claude-haiku-4-5-20251001"


def test_live_call_logs_tokens_and_cost(monkeypatch, caplog):
    _live_env(monkeypatch)

    def handler(_: httpx.Request) -> httpx.Response:
        return httpx.Response(
            200,
            json={
                "content": [{"type": "text", "text": "응답"}],
                "usage": {"input_tokens": 1_000_000, "output_tokens": 1_000_000},
            },
        )

    with caplog.at_level(logging.INFO, logger="ai.claude"):
        asyncio.run(
            claude_service.call_claude(
                "안녕",
                log_context={"operation": "test", "prompt": "로그에 남으면 안 된다"},
                transport=httpx.MockTransport(handler),
            )
        )

    payload = json.loads(caplog.records[-1].getMessage())
    assert payload["event"] == "claude_call"
    assert payload["kind"] == "text"
    assert payload["cost_usd"] == 6.0
    assert payload["operation"] == "test"
    assert "prompt" not in payload


def test_live_call_failure_is_logged_and_raised(monkeypatch, caplog):
    _live_env(monkeypatch)

    def handler(_: httpx.Request) -> httpx.Response:
        return httpx.Response(500, json={"error": "boom"})

    with (
        caplog.at_level(logging.INFO, logger="ai.claude"),
        pytest.raises(httpx.HTTPStatusError),
    ):
        asyncio.run(claude_service.call_claude("안녕", transport=httpx.MockTransport(handler)))

    payload = json.loads(caplog.records[-1].getMessage())
    assert payload["error"].startswith("HTTPStatusError")
    assert payload["cost_usd"] is None


def test_unknown_model_logs_without_cost(monkeypatch, caplog):
    _live_env(monkeypatch)

    def handler(_: httpx.Request) -> httpx.Response:
        return httpx.Response(
            200,
            json={"content": [], "usage": {"input_tokens": 10, "output_tokens": 10}},
        )

    with caplog.at_level(logging.INFO, logger="ai.claude"):
        asyncio.run(
            claude_service.call_claude(
                "안녕", model="unknown-model", transport=httpx.MockTransport(handler)
            )
        )

    assert json.loads(caplog.records[-1].getMessage())["cost_usd"] is None


@pytest.mark.parametrize(
    "raw",
    [
        '{"a": 1}',
        '```json\n{"a": 1}\n```',
        '```JSON\n{"a": 1}\n```',
        '```\n{"a": 1}\n```',
        '분석 결과입니다.\n```json\n{"a": 1}\n```\n참고하세요.',
    ],
)
def test_strip_json_code_block(raw):
    assert json.loads(claude_service.strip_json_code_block(raw)) == {"a": 1}


# --- S15P31E101-517: LLM 공급자 선택(OpenAI) ---


def _openai_env(monkeypatch, key: str | None = "openai-test-key"):
    monkeypatch.setenv("CLAUDE_MOCK", "false")
    monkeypatch.setenv("LLM_PROVIDER", "openai")
    monkeypatch.setenv("OPENAI_BASE_URL", "https://openai.example.invalid")
    monkeypatch.setenv("OPENAI_MODEL", "gpt-4.1-mini")
    if key is None:
        monkeypatch.delenv("OPENAI_API_KEY", raising=False)
    else:
        monkeypatch.setenv("OPENAI_API_KEY", key)


def _openai_reply(text: str = "문장", usage: dict | None = None) -> httpx.Response:
    body = {"choices": [{"message": {"role": "assistant", "content": text}}]}
    if usage is not None:
        body["usage"] = usage
    return httpx.Response(200, json=body)


def _fail(_: httpx.Request) -> httpx.Response:
    raise AssertionError("외부 호출이 일어나면 안 된다")


def test_openai_sends_chat_completions_request(monkeypatch):
    """T2. OpenAI 형식(주소·Bearer·본문)으로 한 번만 보낸다."""
    _openai_env(monkeypatch)
    seen = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append(request)
        return _openai_reply()

    asyncio.run(claude_service.call_claude("안녕", max_tokens=300, transport=httpx.MockTransport(handler)))

    assert len(seen) == 1
    request = seen[0]
    assert str(request.url) == "https://openai.example.invalid/v1/chat/completions"
    assert request.headers["authorization"] == "Bearer openai-test-key"
    assert "x-api-key" not in request.headers
    assert json.loads(request.content) == {
        "model": "gpt-4.1-mini",
        "max_completion_tokens": 300,
        "messages": [{"role": "user", "content": "안녕"}],
    }


def test_openai_returns_message_content(monkeypatch):
    """T3. 응답의 choices[0].message.content를 돌려준다. 비어 있으면 빈 문자열이다."""
    _openai_env(monkeypatch)

    text = asyncio.run(
        claude_service.call_claude("안녕", transport=httpx.MockTransport(lambda _: _openai_reply("좋은 한 주였어요.")))
    )
    empty = asyncio.run(
        claude_service.call_claude("안녕", transport=httpx.MockTransport(lambda _: httpx.Response(200, json={"choices": []})))
    )

    assert text == "좋은 한 주였어요."
    assert empty == ""


def test_openai_without_key_fails_clearly(monkeypatch):
    """T4. 키가 없으면 호출 전에 ClaudeConfigError다."""
    _openai_env(monkeypatch, key=None)

    with pytest.raises(claude_service.ClaudeConfigError, match="OPENAI_API_KEY"):
        asyncio.run(claude_service.call_claude("안녕", transport=httpx.MockTransport(_fail)))


def test_openai_http_error_is_logged_and_raised(monkeypatch, caplog):
    """T5. 4xx·5xx는 그대로 던지고 오류 로그를 남긴다. 응답 본문은 로그에 싣지 않는다."""
    _openai_env(monkeypatch)

    def handler(_: httpx.Request) -> httpx.Response:
        return httpx.Response(500, json={"error": {"message": "secret-body-text"}})

    with caplog.at_level(logging.INFO, logger="ai.claude"):
        with pytest.raises(httpx.HTTPStatusError):
            asyncio.run(claude_service.call_claude("안녕", transport=httpx.MockTransport(handler)))

    payload = json.loads(caplog.records[-1].getMessage())
    assert payload["provider"] == "openai"
    assert payload["error"]
    assert "secret-body-text" not in caplog.text
    assert "openai-test-key" not in caplog.text


def test_openai_logs_tokens(monkeypatch, caplog):
    """T6. OpenAI 토큰 수를 기존 로그 칸 이름으로 옮긴다."""
    _openai_env(monkeypatch)
    reply = _openai_reply(usage={"prompt_tokens": 12, "completion_tokens": 5, "total_tokens": 17})

    with caplog.at_level(logging.INFO, logger="ai.claude"):
        asyncio.run(claude_service.call_claude("안녕", transport=httpx.MockTransport(lambda _: reply)))

    payload = json.loads(caplog.records[-1].getMessage())
    assert payload["provider"] == "openai"
    assert payload["model"] == "gpt-4.1-mini"
    assert payload["input_tokens"] == 12
    assert payload["output_tokens"] == 5


def test_openai_vision_not_supported(monkeypatch):
    """T7. OpenAI에서는 사진 호출을 아직 지원하지 않는다(Q4). 외부 호출이 없다."""
    _openai_env(monkeypatch)

    with pytest.raises(claude_service.ClaudeConfigError, match="사진"):
        asyncio.run(claude_service.call_claude_vision("aW1n", "image/png", "음식", transport=httpx.MockTransport(_fail)))


def test_unknown_provider_fails_clearly(monkeypatch):
    """T8. 모르는 공급자 값은 기본값으로 떨어지지 않고 바로 알린다."""
    monkeypatch.setenv("CLAUDE_MOCK", "false")
    monkeypatch.setenv("LLM_PROVIDER", "gemini")

    with pytest.raises(claude_service.ClaudeConfigError, match="LLM_PROVIDER"):
        asyncio.run(claude_service.call_claude("안녕", transport=httpx.MockTransport(_fail)))


def test_mock_mode_ignores_provider(monkeypatch):
    """T9. mock이면 공급자와 관계없이 외부 호출 없이 고정 문구다."""
    monkeypatch.delenv("CLAUDE_MOCK", raising=False)
    monkeypatch.setenv("LLM_PROVIDER", "openai")

    result = asyncio.run(claude_service.call_claude("안녕", transport=httpx.MockTransport(_fail)))

    assert result == claude_service.MOCK_RESPONSE


def test_openai_ignores_claude_model_argument(monkeypatch):
    """T10. 호출처가 Claude 모델 이름을 넘겨도 OpenAI에는 OPENAI_MODEL을 보낸다."""
    _openai_env(monkeypatch)
    sent = []

    def handler(request: httpx.Request) -> httpx.Response:
        sent.append(json.loads(request.content)["model"])
        return _openai_reply()

    asyncio.run(
        claude_service.call_claude(
            "안녕", model="claude-haiku-4-5-20251001", transport=httpx.MockTransport(handler)
        )
    )

    assert sent == ["gpt-4.1-mini"]


@pytest.mark.parametrize(
    ("raw", "expected"),
    [(None, "claude"), ("", "claude"), ("CLAUDE", "claude"), (" OpenAI ", "openai")],
)
def test_provider_setting_parsing(monkeypatch, raw, expected):
    """T11. 비면 claude, 대소문자·공백은 맞춘다(리뷰 U2)."""
    if raw is None:
        monkeypatch.delenv("LLM_PROVIDER", raising=False)
    else:
        monkeypatch.setenv("LLM_PROVIDER", raw)

    assert load_settings().llm_provider == expected


def test_default_provider_logs_claude(monkeypatch, caplog):
    """T12. 공급자를 정하지 않으면 기존 Claude 경로로 가고 로그에 provider=claude가 남는다(리뷰 U2)."""
    _live_env(monkeypatch)
    seen = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append(str(request.url))
        return httpx.Response(200, json={"content": [{"type": "text", "text": "응답"}]})

    with caplog.at_level(logging.INFO, logger="ai.claude"):
        asyncio.run(claude_service.call_claude("안녕", transport=httpx.MockTransport(handler)))

    assert seen == ["https://gms.example.invalid/v1/messages"]
    assert json.loads(caplog.records[-1].getMessage())["provider"] == "claude"


def test_openai_null_content_and_missing_usage(monkeypatch, caplog):
    """T13. content가 null이면 빈 문자열, usage가 없으면 토큰 0으로 남긴다(리뷰 U2)."""
    _openai_env(monkeypatch)
    reply = httpx.Response(200, json={"choices": [{"message": {"role": "assistant", "content": None}}]})

    with caplog.at_level(logging.INFO, logger="ai.claude"):
        text = asyncio.run(claude_service.call_claude("안녕", transport=httpx.MockTransport(lambda _: reply)))

    payload = json.loads(caplog.records[-1].getMessage())
    assert text == ""
    assert payload["input_tokens"] == 0
    assert payload["output_tokens"] == 0


@pytest.mark.parametrize(
    "base",
    ["https://openai.example.invalid", "https://openai.example.invalid/", "https://openai.example.invalid/v1", "https://openai.example.invalid/v1/"],
)
def test_openai_base_url_with_or_without_v1(monkeypatch, base):
    """T14. 주소 끝에 / 또는 /v1을 붙여 넣어도 /v1/chat/completions로 한 번만 붙는다(리뷰 U3)."""
    _openai_env(monkeypatch)
    monkeypatch.setenv("OPENAI_BASE_URL", base)
    seen = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append(str(request.url))
        return _openai_reply()

    asyncio.run(claude_service.call_claude("안녕", transport=httpx.MockTransport(handler)))

    assert seen == ["https://openai.example.invalid/v1/chat/completions"]
