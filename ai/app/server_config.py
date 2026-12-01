"""Server settings, separate from the source-pinned offline RAG configuration.

The legacy configuration remains unchanged so historical experiment approvals
retain their source hashes. Server callers import this module instead.
"""

from dataclasses import asdict, dataclass, field

from .config import Settings as LegacySettings
from .config import _env_str
from .config import load_settings as load_legacy_settings


def _openai_base_url(raw: str) -> str:
    """Match the server's existing /v1 URL normalization."""
    url = raw.rstrip("/")
    return url[:-3] if url.endswith("/v1") else url


# xAI(Grok) is OpenAI-compatible: same /v1/chat/completions request on another host (S15P31E101-822).
XAI_BASE_URL = "https://api.x.ai"
XAI_MODEL = "grok-4.20-0309-non-reasoning"
# auto: RAG_LCEL_RATIO decides per request; legacy|lcel force one path for every request (S15P31E101-823).
RAG_ORCHESTRATORS = ("auto", "legacy", "lcel")


@dataclass(frozen=True)
class Settings(LegacySettings):
    # Preserve old constructor fields while hiding both server credentials.
    gms_api_key: str = field(repr=False)
    openai_model: str = "gpt-4.1-mini"
    llm_provider: str = "claude"
    openai_base_url: str = "https://api.openai.com"
    xai_api_key: str = field(default="", repr=False)
    xai_model: str = XAI_MODEL
    xai_base_url: str = XAI_BASE_URL
    # v2 chat orchestration: the original function or the LangChain LCEL chain with the same behavior.
    rag_orchestrator: str = "auto"
    # Percentage (0-100) of v2 chat requests that auto sends to lcel. Kept raw; rag_chat.rollout validates it
    # per request so a typo fails the chat clearly instead of failing every other endpoint at startup.
    rag_lcel_ratio: str = "0"


def load_settings() -> Settings:
    values = asdict(load_legacy_settings())
    values.update(
        openai_model=_env_str("OPENAI_MODEL", "gpt-4.1-mini"),
        llm_provider=_env_str("LLM_PROVIDER", "claude").lower(),
        openai_base_url=_openai_base_url(_env_str("OPENAI_BASE_URL", "https://api.openai.com")),
        xai_api_key=_env_str("XAI_API_KEY"),
        xai_model=_env_str("XAI_MODEL", XAI_MODEL),
        xai_base_url=_openai_base_url(_env_str("XAI_BASE_URL", XAI_BASE_URL)),
        rag_orchestrator=_env_str("RAG_ORCHESTRATOR", "auto").lower(),
        rag_lcel_ratio=_env_str("RAG_LCEL_RATIO", "0"),
    )
    return Settings(**values)
