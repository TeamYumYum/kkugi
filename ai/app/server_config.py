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


@dataclass(frozen=True)
class Settings(LegacySettings):
    # Preserve old constructor fields while hiding both server credentials.
    gms_api_key: str = field(repr=False)
    openai_model: str = "gpt-4.1-mini"
    llm_provider: str = "claude"
    openai_base_url: str = "https://api.openai.com"
    s5_local_model_key: str = field(default="", repr=False)


def load_settings() -> Settings:
    values = asdict(load_legacy_settings())
    values.update(
        openai_model=_env_str("OPENAI_MODEL", "gpt-4.1-mini"),
        llm_provider=_env_str("LLM_PROVIDER", "claude").lower(),
        openai_base_url=_openai_base_url(_env_str("OPENAI_BASE_URL", "https://api.openai.com")),
        s5_local_model_key=_env_str("S5_LOCAL_MODEL_KEY", ""),
    )
    return Settings(**values)
