import os
from dataclasses import FrozenInstanceError, replace

import pytest

from app.config import Settings as RagSettings
from app.config import load_settings as load_rag_settings
from app.server_config import Settings, load_settings


def legacy_values():
    return dict(claude_mock=True, gms_api_key="", gms_base_url="", claude_model="mock",
        anthropic_version="mock", mlflow_tracking_uri="", vision_model_name="mock",
        vision_model_stage="mock", model_cache_dir="mock")


def test_server_default_and_rag_explicit_model_contract_are_separate():
    server = load_settings()
    rag = load_rag_settings()
    assert server.openai_model == "gpt-4.1-mini"
    assert server.llm_provider == "claude"
    assert server.openai_base_url == "https://api.openai.com"
    assert server.claude_mock is True
    assert rag.openai_model == ""
    assert rag.openai_api_key == ""


def test_legacy_constructor_without_provider_fields_and_positional_order():
    server = Settings(**legacy_values())
    positional = Settings(*legacy_values().values())
    assert positional == server
    assert server.llm_provider == "claude"
    assert server.openai_base_url == "https://api.openai.com"
    assert server.openai_model == "gpt-4.1-mini"
    assert RagSettings(**legacy_values()).openai_model == ""


def test_new_constructor_fields_and_replace_remain_available():
    server = Settings(**legacy_values(), llm_provider="openai", openai_base_url="https://gateway.invalid",
                      openai_model="explicit-model")
    changed = replace(server, openai_model="other-explicit-model")
    assert changed.llm_provider == "openai"
    assert changed.openai_base_url == "https://gateway.invalid"
    assert server.openai_model == "explicit-model"
    with pytest.raises(FrozenInstanceError):
        server.openai_model = "mutation"


def test_server_and_rag_openai_key_are_not_in_repr(monkeypatch):
    secret = "synthetic-private-openai-key"
    monkeypatch.setenv("OPENAI_API_KEY", secret)
    assert secret not in repr(load_settings())
    assert secret not in repr(load_rag_settings())


def test_server_gms_key_is_not_in_repr(monkeypatch):
    secret = "synthetic-private-gms-key"
    monkeypatch.setenv("GMS_API_KEY", secret)
    assert secret not in repr(load_settings())


@pytest.mark.parametrize("raw, expected", [
    (None, "https://api.openai.com"), ("", "https://api.openai.com"),
    ("https://gateway.invalid/v1/", "https://gateway.invalid"),
    (" https://gateway.invalid/ ", "https://gateway.invalid"),
])
def test_url_normalization_matches_server_contract(monkeypatch, raw, expected):
    if raw is None:
        monkeypatch.delenv("OPENAI_BASE_URL", raising=False)
    else:
        monkeypatch.setenv("OPENAI_BASE_URL", raw)
    assert load_settings().openai_base_url == expected


def test_explicit_shared_values_are_preserved_without_environment_mutation(monkeypatch):
    monkeypatch.setenv("LLM_PROVIDER", " OpenAI ")
    monkeypatch.setenv("OPENAI_MODEL", " explicit-model ")
    monkeypatch.setenv("OPENAI_API_KEY", " synthetic-key ")
    before = {name: os.environ[name] for name in ("LLM_PROVIDER", "OPENAI_MODEL", "OPENAI_API_KEY")}
    server = load_settings()
    rag = load_rag_settings()
    assert server.llm_provider == "openai"
    assert server.openai_model == rag.openai_model == "explicit-model"
    assert server.openai_api_key == rag.openai_api_key == "synthetic-key"
    assert {name: os.environ[name] for name in before} == before


@pytest.mark.parametrize("raw", [None, "", "   "])
def test_empty_server_model_uses_server_default_without_changing_rag(monkeypatch, raw):
    if raw is None:
        monkeypatch.delenv("OPENAI_MODEL", raising=False)
    else:
        monkeypatch.setenv("OPENAI_MODEL", raw)
    assert load_settings().openai_model == "gpt-4.1-mini"
    assert load_rag_settings().openai_model == ""
