"""환경 변수 설정. 값은 `infra/.env`(compose) 또는 개인 셸 환경에서 주입한다.

Secret(`GMS_API_KEY`, `OPENAI_API_KEY`)의 기본값은 두지 않는다(docs/secret-environment-variables.md).
"""

import os
from dataclasses import dataclass


def _env_bool(name: str, default: bool) -> bool:
    raw = os.environ.get(name)
    if raw is None or raw.strip() == "":
        return default
    return raw.strip().lower() in {"1", "true", "yes", "on"}


def _env_str(name: str, default: str = "") -> str:
    raw = os.environ.get(name)
    if raw is None or raw.strip() == "":
        return default
    return raw.strip()


def _openai_base_url(raw: str) -> str:
    """끝의 `/`와 `/v1`을 뗀다. 요청은 `/v1/chat/completions`로 붙여 보낸다.

    OpenAI SDK의 같은 이름 변수는 `/v1`까지 넣는 관례라, 그대로 넣으면 `/v1/v1/...`로 가서 404가 난다(S15P31E101-517 리뷰 U3).
    """
    url = raw.rstrip("/")
    if url.endswith("/v1"):
        url = url[: -len("/v1")]
    return url


@dataclass(frozen=True)
class Settings:
    # Claude(SSAFY GMS 경유). 기본은 mock — 크레딧을 쓰지 않는다.
    claude_mock: bool
    gms_api_key: str
    gms_base_url: str
    claude_model: str
    anthropic_version: str

    # LLM 공급자(S15P31E101-517). "claude"(기본, GMS 경유) 또는 "openai". mock 여부는 claude_mock 하나로 정한다.
    llm_provider: str
    openai_api_key: str
    openai_base_url: str
    openai_model: str

    # MLflow 레지스트리(ADR-11). 비어 있으면 레지스트리를 건너뛰고 로컬 캐시만 본다.
    mlflow_tracking_uri: str
    vision_model_name: str
    vision_model_stage: str
    model_cache_dir: str


def load_settings() -> Settings:
    return Settings(
        claude_mock=_env_bool("CLAUDE_MOCK", True),
        gms_api_key=_env_str("GMS_API_KEY"),
        gms_base_url=_env_str("GMS_BASE_URL"),
        claude_model=_env_str("CLAUDE_MODEL", "claude-haiku-4-5-20251001"),
        anthropic_version=_env_str("ANTHROPIC_VERSION", "2023-06-01"),
        llm_provider=_env_str("LLM_PROVIDER", "claude").lower(),
        openai_api_key=_env_str("OPENAI_API_KEY"),
        openai_base_url=_openai_base_url(_env_str("OPENAI_BASE_URL", "https://api.openai.com")),
        openai_model=_env_str("OPENAI_MODEL", "gpt-4.1-mini"),
        mlflow_tracking_uri=_env_str("MLFLOW_TRACKING_URI"),
        vision_model_name=_env_str("VISION_MODEL_NAME", "nyamnyam-vision"),
        vision_model_stage=_env_str("VISION_MODEL_STAGE", "Production"),
        model_cache_dir=_env_str("MODEL_CACHE_DIR", "model-cache"),
    )
