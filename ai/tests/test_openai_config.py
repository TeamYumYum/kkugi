from app.config import load_settings


def test_openai_defaults_do_not_change_claude_mock(monkeypatch):
    monkeypatch.delenv("OPENAI_API_KEY", raising=False)
    monkeypatch.delenv("OPENAI_MODEL", raising=False)
    settings = load_settings()
    assert settings.openai_api_key == ""
    assert settings.openai_model == ""
    assert settings.claude_mock is True


def test_openai_settings_are_independent(monkeypatch):
    monkeypatch.setenv("OPENAI_API_KEY", "  synthetic-openai-test-key  ")
    monkeypatch.setenv("OPENAI_MODEL", "  agreed-model-snapshot  ")
    settings = load_settings()
    assert settings.openai_api_key == "synthetic-openai-test-key"
    assert settings.openai_model == "agreed-model-snapshot"
    assert settings.gms_api_key == ""
    assert settings.gms_base_url == ""
    assert settings.claude_model == "claude-haiku-4-5-20251001"
    assert settings.claude_mock is True


def test_openai_secret_is_hidden_from_settings_repr(monkeypatch):
    secret = "synthetic-private-openai-key"
    monkeypatch.setenv("OPENAI_API_KEY", secret)
    assert secret not in repr(load_settings())
