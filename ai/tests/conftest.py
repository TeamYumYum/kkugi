import pytest


@pytest.fixture(autouse=True)
def isolated_env(monkeypatch, tmp_path):
    """개인 셸 환경의 값이 테스트에 섞이지 않게 관련 변수를 고정한다."""
    # LLM_PROVIDER·OPENAI_*도 지운다. 셸에 실제 키가 있어도 테스트가 외부 API를 부르지 않게 한다(S15P31E101-517 리뷰 U1)
    for name in (
        "GMS_API_KEY",
        "GMS_BASE_URL",
        "CLAUDE_MODEL",
        "MLFLOW_TRACKING_URI",
        "LLM_PROVIDER",
        "OPENAI_API_KEY",
        "OPENAI_BASE_URL",
        "OPENAI_MODEL",
        "XAI_API_KEY",
        "XAI_BASE_URL",
        "XAI_MODEL",
        "RAG_ORCHESTRATOR",
        "RAG_LCEL_RATIO",
        "S5_LOCAL_MODEL_KEY",
    ):
        monkeypatch.delenv(name, raising=False)
    # 같은 테스트를 LCEL 경로로 다시 돌릴 때만 명시적으로 켠다(S15P31E101-822).
    import os
    if os.environ.get("KKUGI_TEST_RAG_ORCHESTRATOR"):
        monkeypatch.setenv("RAG_ORCHESTRATOR", os.environ["KKUGI_TEST_RAG_ORCHESTRATOR"])
    # 비율 분기(auto)로 같은 테스트를 다시 돌릴 때만 켠다(S15P31E101-823).
    if os.environ.get("KKUGI_TEST_RAG_LCEL_RATIO"):
        monkeypatch.setenv("RAG_LCEL_RATIO", os.environ["KKUGI_TEST_RAG_LCEL_RATIO"])
    monkeypatch.setenv("CLAUDE_MOCK", "true")
    monkeypatch.setenv("MODEL_CACHE_DIR", str(tmp_path / "model-cache"))
    yield
