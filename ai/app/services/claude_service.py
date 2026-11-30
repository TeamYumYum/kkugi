"""Claude 호출의 단일 진입점(ADR-11). 모든 router·service는 이 모듈의 함수만 쓴다.

- `CLAUDE_MOCK=true`(기본): 외부 호출 없이 고정 응답을 돌려준다.
- `CLAUDE_MOCK=false`: `LLM_PROVIDER`가 비었거나 `claude`면 SSAFY GMS(Anthropic Messages API 호환)로,
  `openai`면 OpenAI Chat Completions로(S15P31E101-517), `xai`면 같은 형식으로 xAI(Grok)에
  호출한다(S15P31E101-822). 고른 공급자 한 곳만 부른다.
  함수 이름과 사용법은 공급자와 관계없이 같다. OpenAI에서는 사진 호출(`call_claude_vision`)을 아직 지원하지 않는다.
  `GMS_API_KEY`·`GMS_BASE_URL`이 없으면 조용히 mock으로 떨어지지 않고 명확한 오류를 낸다.
- 실제 호출 1건마다 지연·토큰·비용을 구조화 로그(`ai.claude`)로 남긴다.

v1 `ai/app/services/claude_service.py`에서 이식했다. 도메인별 프롬프트와 mock 문구는
각 스토리에서 해당 router·service 쪽으로 옮긴다.
"""

import asyncio
import json
import logging
import time
from collections.abc import AsyncIterator, Callable
from dataclasses import dataclass

import httpx

from ..server_config import Settings, load_settings

logger = logging.getLogger("ai.claude")

MOCK_RESPONSE = "[mock] 냠냠코치 응답입니다. CLAUDE_MOCK=false로 실제 호출을 켭니다."

# 음식 사진 인식 mock 응답(v1 형식). Meal 응답 계약이 정해지면 그 형식에 맞춘다.
MOCK_VISION_RESPONSE = json.dumps(
    {
        "detected_items": [
            {
                "name": "닭가슴살",
                "estimated_grams": 150.0,
                "kcal": 165.0,
                "protein_g": 31.0,
                "carb_g": 0.0,
                "fat_g": 3.6,
            },
            {
                "name": "현미밥",
                "estimated_grams": 200.0,
                "kcal": 278.0,
                "protein_g": 5.6,
                "carb_g": 58.0,
                "fat_g": 1.6,
            },
        ],
        "ai_comment": "[mock] 고단백 균형 식단이네요! 단백질 섭취가 훌륭합니다.",
    },
    ensure_ascii=False,
)

# 모델별 $/1M 토큰 단가 (input, output). 확인된 모델만 등록 — 없는 모델은 cost_usd=None으로 로깅.
# 출처: platform.claude.com/docs/en/about-claude/pricing (2026-09-11 확인, v1)
_PRICING_USD_PER_1M: dict[str, tuple[float, float]] = {
    "claude-haiku-4-5-20251001": (1.00, 5.00),
    "claude-opus-4-5-20251101": (5.00, 25.00),
    # xAI 200k 토큰 미만 단가. 출처: docs.x.ai/docs/models (2026-11-30 확인, S15P31E101-822)
    "grok-4.20-0309-non-reasoning": (1.25, 2.50),
    "grok-4.20-0309-reasoning": (1.25, 2.50),
    "grok-4.3": (1.25, 2.50),
    "grok-4.5": (2.00, 6.00),
    "grok-4.6": (2.00, 6.00),
    "grok-4.7": (2.00, 6.00),
}

# 로그에 실어도 되는 호출 맥락 키. 프롬프트·개인정보가 로그로 새지 않게 허용 목록으로 둔다.
_LOG_CONTEXT_KEYS = ("operation", "coaching_run_id")


class ClaudeConfigError(RuntimeError):
    """실제 호출 모드인데 필수 설정이 없을 때."""


@dataclass(frozen=True)
class CallMetadata:
    model: str
    mock: bool
    input_tokens: int | None
    output_tokens: int | None
    stop_reason: str | None


def _token_count(usage: dict, name: str) -> int | None:
    value = usage.get(name)
    return value if type(value) is int and value >= 0 else None


def is_mock(settings: Settings | None = None) -> bool:
    return (settings or load_settings()).claude_mock


def strip_json_code_block(raw: str) -> str:
    """Claude 응답에서 ```json ... ``` 코드블록 마커를 제거하고 JSON 본문만 반환한다."""
    cleaned = raw.strip()
    if "```" in cleaned:
        parts = cleaned.split("```")
        cleaned = parts[1] if len(parts) > 1 else cleaned
        if cleaned.lower().startswith("json"):
            cleaned = cleaned[4:]
    return cleaned.strip()


async def call_claude(
    prompt: str,
    *,
    model: str | None = None,
    max_tokens: int = 1000,
    log_context: dict[str, str] | None = None,
    settings: Settings | None = None,
    transport: httpx.AsyncBaseTransport | None = None,
    system: str | None = None,
    on_metadata: Callable[[CallMetadata], None] | None = None,
    chat_payload: dict | None = None,
    chat_mock: dict | None = None,
    verified_chat_request: dict | None = None,
) -> str | AsyncIterator[str] | dict:
    """프롬프트 하나를 보내고 응답 본문 텍스트를 돌려준다."""
    settings = settings or load_settings()
    if verified_chat_request is not None:
        return _verified_chat(settings, verified_chat_request, transport, on_metadata, chat_mock)
    if chat_payload is not None:
        return _stream_rag_chat(settings, chat_payload, chat_mock, transport)
    if settings.claude_mock:
        if on_metadata is not None:
            on_metadata(CallMetadata(model or settings.claude_model, True, None, None, "mock"))
        return MOCK_RESPONSE

    return await _post_messages(
        kind="text",
        content=prompt,
        model=model or settings.claude_model,
        max_tokens=max_tokens,
        timeout=30.0,
        log_context=log_context,
        settings=settings,
        transport=transport,
        system=system,
        on_metadata=on_metadata,
    )


async def call_claude_vision(
    image_base64: str,
    media_type: str,
    prompt: str,
    *,
    model: str | None = None,
    max_tokens: int = 800,
    log_context: dict[str, str] | None = None,
    settings: Settings | None = None,
    transport: httpx.AsyncBaseTransport | None = None,
) -> str:
    """이미지(base64) 한 장과 프롬프트를 보내고 응답 본문 텍스트를 돌려준다. Claude 공급자에서만 쓴다."""
    settings = settings or load_settings()
    if settings.claude_mock:
        return MOCK_VISION_RESPONSE
    provider = _provider(settings)
    if provider != "claude":
        # 지금 호출처가 없어 이미지 형식 변환은 만들지 않았다(S15P31E101-517 Q4)
        raise ClaudeConfigError(f"LLM_PROVIDER={provider}에서는 사진 호출을 아직 지원하지 않습니다.")

    content = [
        {
            "type": "image",
            "source": {"type": "base64", "media_type": media_type, "data": image_base64},
        },
        {"type": "text", "text": prompt},
    ]
    return await _post_messages(
        kind="vision",
        content=content,
        model=model or settings.claude_model,
        max_tokens=max_tokens,
        timeout=25.0,
        log_context=log_context,
        settings=settings,
        transport=transport,
    )


async def _post_messages(
    *,
    kind: str,
    content: str | list[dict],
    model: str,
    max_tokens: int,
    timeout: float,
    log_context: dict[str, str] | None,
    settings: Settings,
    transport: httpx.AsyncBaseTransport | None,
    system: str | None = None,
    on_metadata: Callable[[CallMetadata], None] | None = None,
) -> str:
    provider = _provider(settings)
    if provider in _OPENAI_COMPATIBLE:
        return await _post_openai(
            provider=provider,
            kind=kind,
            content=content,
            max_tokens=max_tokens,
            timeout=timeout,
            log_context=log_context,
            settings=settings,
            transport=transport,
            system=system,
            on_metadata=on_metadata,
        )

    if not settings.gms_api_key or not settings.gms_base_url:
        raise ClaudeConfigError(
            "CLAUDE_MOCK=false인데 GMS_API_KEY 또는 GMS_BASE_URL이 비어 있습니다. "
            "infra/.env(또는 셸 환경)에 값을 넣거나 CLAUDE_MOCK=true로 두세요."
        )

    start = time.monotonic()
    try:
        async with httpx.AsyncClient(
            base_url=settings.gms_base_url, timeout=timeout, transport=transport
        ) as client:
            response = await client.post(
                "/v1/messages",
                headers={
                    "x-api-key": settings.gms_api_key,
                    "anthropic-version": settings.anthropic_version,
                    "content-type": "application/json",
                },
                json={
                    **({"system": system} if system is not None else {}),
                    "model": model,
                    "max_tokens": max_tokens,
                    "messages": [{"role": "user", "content": content}],
                },
            )
            response.raise_for_status()
    except Exception as e:
        _log_claude_call(
            kind=kind,
            model=model,
            latency_ms=(time.monotonic() - start) * 1000,
            usage=None,
            error=f"{type(e).__name__}: {e}",
            log_context=log_context,
        )
        raise

    body = response.json()
    if on_metadata is not None:
        usage = body.get("usage") if isinstance(body.get("usage"), dict) else {}
        reason = body.get("stop_reason")
        on_metadata(CallMetadata(model, False, _token_count(usage, "input_tokens"),
                                 _token_count(usage, "output_tokens"),
                                 reason if isinstance(reason, str) else None))
    _log_claude_call(
        kind=kind,
        model=model,
        latency_ms=(time.monotonic() - start) * 1000,
        usage=body.get("usage"),
        log_context=log_context,
    )
    return "".join(
        block.get("text", "") for block in body.get("content", []) if block.get("type") == "text"
    )


_PROVIDERS = ("claude", "openai", "xai")
# OpenAI Chat Completions 형식을 받는 공급자. xAI는 같은 경로·본문을 받는다(S15P31E101-822).
_OPENAI_COMPATIBLE = ("openai", "xai")


def _provider(settings: Settings) -> str:
    """설정한 공급자. 모르는 값이면 조용히 기본값으로 떨어지지 않고 바로 알린다."""
    if settings.llm_provider not in _PROVIDERS:
        raise ClaudeConfigError(
            f"LLM_PROVIDER는 {', '.join(_PROVIDERS)} 중 하나여야 합니다. infra/.env(또는 셸 환경)를 확인하세요."
        )
    return settings.llm_provider


def _compatible_endpoint(settings: Settings, provider: str) -> tuple[str, str, str, str]:
    """(주소, 키, 모델, 키 변수 이름). 호출처는 공급자를 모른다."""
    if provider == "xai":
        return settings.xai_base_url, settings.xai_api_key, settings.xai_model, "XAI_API_KEY"
    return settings.openai_base_url, settings.openai_api_key, settings.openai_model, "OPENAI_API_KEY"


async def _post_openai(
    *,
    provider: str = "openai",
    kind: str,
    content: str,
    max_tokens: int,
    timeout: float,
    log_context: dict[str, str] | None,
    settings: Settings,
    transport: httpx.AsyncBaseTransport | None,
    system: str | None = None,
    on_metadata: Callable[[CallMetadata], None] | None = None,
) -> str:
    """OpenAI 호환 Chat Completions로 글 하나를 보낸다. 모델은 호출처 인자가 아니라 `OPENAI_MODEL`·`XAI_MODEL`이다.

    호출처가 넘기는 모델 이름은 Claude 모델이라 OpenAI에 보내면 실패하기 때문이다(S15P31E101-517 D5).
    본문은 model·max_completion_tokens·messages 세 필드만 보낸다. Grok 추론 모델이 거부하는
    presence_penalty·frequency_penalty·stop과 모델마다 지원이 다른 reasoning_effort는 넣지 않는다.
    """
    base_url, api_key, model, key_name = _compatible_endpoint(settings, provider)
    if not api_key:
        raise ClaudeConfigError(
            f"LLM_PROVIDER={provider}인데 {key_name}가 비어 있습니다. "
            "infra/.env(또는 셸 환경)에 값을 넣거나 CLAUDE_MOCK=true로 두세요."
        )

    start = time.monotonic()
    try:
        async with httpx.AsyncClient(
            base_url=base_url, timeout=timeout, transport=transport
        ) as client:
            response = await client.post(
                "/v1/chat/completions",
                headers={
                    "Authorization": f"Bearer {api_key}",
                    "content-type": "application/json",
                },
                json={
                    "model": model,
                    "max_completion_tokens": max_tokens,
                    "messages": ([{"role": "system", "content": system}] if system is not None else [])
                    + [{"role": "user", "content": content}],
                },
            )
            response.raise_for_status()
    except Exception as e:
        _log_claude_call(
            kind=kind,
            model=model,
            latency_ms=(time.monotonic() - start) * 1000,
            usage=None,
            error=f"{type(e).__name__}: {e}",
            log_context=log_context,
            provider=provider,
        )
        raise

    body = response.json()
    usage = body.get("usage")
    _log_claude_call(
        kind=kind,
        model=model,
        latency_ms=(time.monotonic() - start) * 1000,
        # 기존 로그 칸 이름에 맞춘다
        usage=None
        if usage is None
        else {
            "input_tokens": usage.get("prompt_tokens", 0),
            "output_tokens": usage.get("completion_tokens", 0),
        },
        log_context=log_context,
        provider=provider,
    )
    choices = body.get("choices") or []
    if on_metadata is not None:
        counts = usage if isinstance(usage, dict) else {}
        reason = choices[0].get("finish_reason") if choices else None
        on_metadata(CallMetadata(model, False, _token_count(counts, "prompt_tokens"),
                                 _token_count(counts, "completion_tokens"),
                                 "max_tokens" if reason == "length" else reason))
    if not choices:
        return ""
    return (choices[0].get("message") or {}).get("content") or ""


def _log_claude_call(
    *,
    kind: str,
    model: str,
    latency_ms: float,
    usage: dict | None,
    error: str | None = None,
    log_context: dict[str, str] | None = None,
    provider: str = "claude",
) -> None:
    """Claude 호출 1건의 latency/토큰/비용을 구조화 로그로 남긴다."""
    input_tokens = (usage or {}).get("input_tokens", 0)
    output_tokens = (usage or {}).get("output_tokens", 0)

    pricing = _PRICING_USD_PER_1M.get(model)
    cost_usd = None
    if pricing and usage is not None:
        cost_usd = round(
            input_tokens / 1_000_000 * pricing[0] + output_tokens / 1_000_000 * pricing[1],
            6,
        )

    payload = {
        "event": "claude_call",
        "provider": provider,  # "claude" | "openai" | "xai"
        "kind": kind,  # "text" | "vision"
        "model": model,
        "latency_ms": round(latency_ms, 1),
        "input_tokens": input_tokens,
        "output_tokens": output_tokens,
        "cost_usd": cost_usd,
        "error": error,
    }
    if log_context:
        payload.update({key: log_context[key] for key in _LOG_CONTEXT_KEYS if key in log_context})
    logger.info(json.dumps(payload, ensure_ascii=False))


async def _verified_chat(settings, payload, transport=None, on_metadata=None, mock=None):
    """One streamed generation for every nutrition question; no counting or retry."""
    from app.rag_chat.errors import ChatFailure
    from app.rag_chat.direct.verification import MODEL
    from app.rag_chat.direct.response import SCHEMA, SYSTEM
    from app.rag_chat.provider import events

    if settings.claude_mock:
        raw = json.dumps(mock, ensure_ascii=False)
        for offset in range(0, len(raw), 32):
            await asyncio.sleep(0)
            yield raw[offset:offset+32]
        return
    if (settings.llm_provider != 'openai' or not settings.openai_api_key or
            settings.openai_base_url != 'https://api.openai.com' or
            payload.get('model') != MODEL or payload.get('reasoning_effort') != 'none' or
            payload.get('max_completion_tokens') != 650 or payload.get('stream') is not True or
            payload.get('stream_options') != {'include_usage':True} or
            set(payload) != {'model','reasoning_effort','max_completion_tokens','messages',
                             'response_format','stream','stream_options'} or
            payload['response_format'] != {'type':'json_schema','json_schema':
                {'name':'rag_answer','strict':True,'schema':SCHEMA}} or
            not isinstance(payload.get('messages'), list) or len(payload['messages']) != 2 or
            payload['messages'][0] != {'role':'system','content':SYSTEM} or
            payload['messages'][1].get('role') != 'user'):
        raise ChatFailure('GENERATION_FAILED')
    if len(json.dumps(payload, ensure_ascii=False).encode()) > 24000:
        raise ChatFailure('INPUT_LIMIT_EXCEEDED')
    start = time.monotonic()
    usage = None
    error = 'GENERATION_FAILED'
    try:
        async with httpx.AsyncClient(base_url=settings.openai_base_url,
                headers={'Authorization':'Bearer '+settings.openai_api_key},
                timeout=httpx.Timeout(120, connect=10), transport=transport, trust_env=False) as client:
            async with client.stream('POST', '/v1/chat/completions', json=payload) as response:
                response.raise_for_status()
                if response.headers.get('content-type','').split(';')[0].strip().lower() != 'text/event-stream':
                    raise ValueError('provider media type')
                identity = None
                finished = done = False
                length = 0
                async for body in events(response, allow_done=True):
                    if done:
                        raise ValueError('data after done')
                    if body == '[DONE]':
                        if not finished:
                            raise ValueError('premature done')
                        done = True
                        continue
                    if (not isinstance(body, dict) or body.get('model') != MODEL or
                            body.get('object') != 'chat.completion.chunk' or not body.get('id')):
                        raise ValueError('completion identity')
                    if identity is not None and identity != body['id']:
                        raise ValueError('changed completion')
                    identity = body['id']
                    if body['choices'] == []:
                        if not finished or usage is not None or not isinstance(body.get('usage'), dict):
                            raise ValueError('usage position')
                        usage = body['usage']
                        continue
                    if finished:
                        raise ValueError('data after finish')
                    choice, = body['choices']
                    delta = choice['delta']
                    if (type(choice.get('index')) is not int or choice['index'] != 0 or
                            not isinstance(delta, dict) or set(delta) - {'role','content','refusal'} or
                            delta.get('role', 'assistant') != 'assistant' or delta.get('refusal')):
                        raise ValueError('unexpected delta')
                    text = delta.get('content')
                    if text is not None:
                        if not isinstance(text, str):
                            raise ValueError('content type')
                        length += len(text.encode())
                        if length > 20000:
                            raise ValueError('response size')
                        yield text
                    reason = choice.get('finish_reason')
                    if reason is not None:
                        if reason != 'stop':
                            raise ValueError('incomplete generation')
                        finished = True
                if not done or not length:
                    raise ValueError('incomplete stream')
        if on_metadata is not None:
            on_metadata(CallMetadata(MODEL, False, _token_count(usage or {},'prompt_tokens'),
                                     _token_count(usage or {},'completion_tokens'), 'stop'))
        error = None
    except httpx.TimeoutException:
        error = 'CHAT_TIMEOUT'
        raise ChatFailure(error) from None
    except asyncio.CancelledError:
        error = 'cancelled'
        raise
    except (httpx.HTTPError, KeyError, ValueError, TypeError, AttributeError, UnicodeError):
        raise ChatFailure('GENERATION_FAILED') from None
    finally:
        _log_claude_call(kind='verified_nutrition_chat', model=MODEL, latency_ms=(time.monotonic()-start)*1000,
                        usage={'input_tokens':_token_count(usage or {},'prompt_tokens') or 0,
                               'output_tokens':_token_count(usage or {},'completion_tokens') or 0},
                        error=error, provider='openai')


async def _stream_rag_chat(settings, payload, mock, transport=None):
    from app.rag_chat.errors import ChatFailure
    from app.rag_chat.provider import events
    from app.services.openai_service import INPUT_LIMIT, MODEL, encode

    if settings.claude_mock:
        raw = json.dumps({'result': mock}, ensure_ascii=False)
        for offset in range(0, len(raw), 32):
            await asyncio.sleep(0)
            yield raw[offset:offset+32]
        return
    if (settings.llm_provider != 'openai' or not settings.openai_api_key or
            settings.openai_base_url != 'https://api.openai.com'):
        raise ChatFailure('GENERATION_FAILED')
    if len(encode({**payload,'stream':True})) > 12000:
        raise ChatFailure('INPUT_LIMIT_EXCEEDED')
    headers = {'Authorization': 'Bearer ' + settings.openai_api_key}
    start = time.monotonic()
    try:
        async with httpx.AsyncClient(base_url=settings.openai_base_url, headers=headers,
                timeout=httpx.Timeout(120, connect=2), transport=transport, trust_env=False) as client:
            counted = await client.post('/v1/responses/input_tokens', json={
                k:payload[k] for k in ('model','instructions','input','text','reasoning')})
            counted.raise_for_status()
            data = counted.json()
            n = data['input_tokens']
            if data.get('object') != 'response.input_tokens' or type(n) != int or n < 0:
                raise ValueError('count')
            if n > INPUT_LIMIT:
                raise ChatFailure('INPUT_LIMIT_EXCEEDED')
            async with client.stream('POST','/v1/responses',json={**payload,'stream':True}) as response:
                response.raise_for_status()
                if response.headers.get('Content-Type','').split(';')[0].strip().lower() != 'text/event-stream':
                    raise ValueError('provider media type')
                rid = item = None
                text = ''
                async for event in events(response):
                    kind = event['type']
                    if kind == 'response.created':
                        body = event['response']
                        if rid or body['model'] != MODEL or not body['id']:
                            raise ValueError('identity')
                        rid = body['id']
                    elif kind == 'response.output_text.delta':
                        if (not rid or event['output_index'] != 0 or event['content_index'] != 0 or
                                not event['item_id'] or item and item != event['item_id']):
                            raise ValueError('unexpected item')
                        item = event['item_id']
                        text += event['delta']
                        if len(text.encode()) > 20000:
                            raise ValueError('size')
                        yield event['delta']
                    elif kind == 'response.completed':
                        body = event['response']
                        msg, = body['output']
                        content, = msg['content']
                        if (not rid or body['id'] != rid or body['model'] != MODEL or
                                body['status'] != 'completed' or body.get('error') or body.get('incomplete_details') or
                                msg.get('status') != 'completed' or content.get('annotations') or
                                msg['type'] != 'message' or msg['role'] != 'assistant' or
                                msg['id'] != item or content['type'] != 'output_text' or content['text'] != text):
                            raise ValueError('inconsistent completion')
                        _log_claude_call(kind="rag_chat", model=MODEL, latency_ms=(time.monotonic()-start)*1000,
                                        usage=body.get("usage"), error=None, log_context=None, provider="openai")
                        return
                    elif kind not in {'response.in_progress','response.output_item.added',
                            'response.output_item.done','response.content_part.added',
                            'response.content_part.done','response.output_text.done'}:
                        raise ValueError('unexpected provider event')
                raise ValueError('incomplete generation')
    except httpx.TimeoutException:
        raise ChatFailure('CHAT_TIMEOUT') from None
    except (httpx.HTTPError, KeyError, ValueError, TypeError, AttributeError):
        raise ChatFailure('GENERATION_FAILED') from None
