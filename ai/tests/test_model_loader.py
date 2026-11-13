from pathlib import Path

from app.server_config import load_settings
from app.model_loader import load_detector, load_model


def _registry_down(*_args):
    raise ConnectionError("mlflow unreachable")


def _registry_with_v3(_uri: str, _name: str, _stage: str, dst: Path) -> str:
    (dst / "weights.bin").write_bytes(b"v3")
    return "3"


def test_no_tracking_uri_and_no_cache_returns_none():
    assert load_model(load_settings(), fetch=_registry_down) is None


def test_registry_down_without_cache_returns_none(monkeypatch):
    monkeypatch.setenv("MLFLOW_TRACKING_URI", "http://mlflow:5000")

    assert load_model(load_settings(), fetch=_registry_down) is None


def test_registry_download_is_cached_then_used_as_fallback(monkeypatch):
    monkeypatch.setenv("MLFLOW_TRACKING_URI", "http://mlflow:5000")
    settings = load_settings()

    first = load_model(settings, fetch=_registry_with_v3)
    assert first is not None
    assert (first.source, first.version, first.stage) == ("registry", "3", "Production")
    assert (Path(first.path) / "weights.bin").read_bytes() == b"v3"

    fallback = load_model(settings, fetch=_registry_down)
    assert fallback is not None
    assert (fallback.source, fallback.version) == ("cache", "3")
    assert (Path(fallback.path) / "weights.bin").read_bytes() == b"v3"


def test_registry_without_production_version_falls_back_to_cache(monkeypatch):
    monkeypatch.setenv("MLFLOW_TRACKING_URI", "http://mlflow:5000")
    settings = load_settings()
    load_model(settings, fetch=_registry_with_v3)

    result = load_model(settings, fetch=lambda *_: None)

    assert result is not None
    assert (result.source, result.version) == ("cache", "3")


def test_real_mlflow_client_unreachable_does_not_raise(monkeypatch):
    # 실제 MLflow 클라이언트로 닿지 않는 주소를 조회해도 예외 없이 폴백한다.
    monkeypatch.setenv("MLFLOW_TRACKING_URI", "http://127.0.0.1:9")

    assert load_model(load_settings()) is None


# ---- 탐지 모델(S15P31E101-661): 레지스트리의 stage가 켜고 끄는 스위치다 ----

def _detector_env(monkeypatch):
    monkeypatch.setenv("MLFLOW_TRACKING_URI", "http://mlflow:5000")
    for name in ("VISION_DETECTOR_MODEL_NAME", "VISION_DETECTOR_STAGE", "VISION_DETECTOR_ENABLED"):
        monkeypatch.delenv(name, raising=False)
    return load_settings()


def _registry_by_name(_uri: str, name: str, _stage: str, dst: Path) -> str:
    (dst / "weights.bin").write_bytes(name.encode())
    return "3"


def test_detector_cached_separately(monkeypatch):
    settings = _detector_env(monkeypatch)

    classifier = load_model(settings, fetch=_registry_by_name)
    detector = load_detector(settings, fetch=_registry_by_name)

    assert (classifier.name, detector.name) == ("nyamnyam-vision", "nyamnyam-vision-detector")
    assert classifier.path != detector.path
    assert (Path(classifier.path) / "weights.bin").read_bytes() == b"nyamnyam-vision"
    assert (Path(detector.path) / "weights.bin").read_bytes() == b"nyamnyam-vision-detector"


def test_detector_registry_down_uses_cache_or_none(monkeypatch):
    settings = _detector_env(monkeypatch)
    assert load_detector(settings, fetch=_registry_down) is None

    load_detector(settings, fetch=_registry_with_v3)
    fallback = load_detector(settings, fetch=_registry_down)

    assert fallback is not None and (fallback.source, fallback.version, fallback.stage) == ("cache", "3", "Production")


def test_detector_no_version_ignores_cache(monkeypatch):
    """Production에서 내린 탐지 모델은 캐시로 되살아나지 않는다. 같은 조건의 분류 모델은 지금처럼 캐시를 쓴다."""
    settings = _detector_env(monkeypatch)
    load_model(settings, fetch=_registry_with_v3)
    load_detector(settings, fetch=_registry_with_v3)

    assert load_detector(settings, fetch=lambda *_: None) is None
    assert load_model(settings, fetch=lambda *_: None).source == "cache"


def test_detector_cache_requires_same_stage_and_is_cleared(monkeypatch):
    settings = _detector_env(monkeypatch)
    monkeypatch.setenv("VISION_DETECTOR_STAGE", "Staging")
    staged = load_detector(settings, fetch=_registry_with_v3)
    assert staged is not None and staged.stage == "Staging"

    monkeypatch.setenv("VISION_DETECTOR_STAGE", "Production")
    assert load_detector(settings, fetch=_registry_down) is None  # 장애 중에도 다른 stage의 캐시는 쓰지 않는다

    assert load_detector(settings, fetch=lambda *_: None) is None
    assert not (Path(settings.model_cache_dir) / "nyamnyam-vision-detector").exists()  # "버전 없음" 응답이면 캐시를 지운다
    assert load_detector(settings, fetch=_registry_down) is None


def test_detector_disabled_by_env_skips_registry(monkeypatch):
    settings = _detector_env(monkeypatch)
    monkeypatch.setenv("VISION_DETECTOR_ENABLED", "false")

    def must_not_fetch(*_):
        raise AssertionError("탐지를 껐는데 레지스트리를 조회했다")

    assert load_detector(settings, fetch=must_not_fetch) is None


def test_missing_registered_model_counts_as_no_version(monkeypatch):
    """등록 모델을 지운 경우도 "버전 없음"이다. 장애로 보고 캐시로 탐지를 켜지 않는다."""
    import mlflow
    from mlflow.exceptions import MlflowException
    from mlflow.protos.databricks_pb2 import RESOURCE_DOES_NOT_EXIST

    settings = _detector_env(monkeypatch)
    load_detector(settings, fetch=_registry_with_v3)

    class Gone:
        def __init__(self, **_):
            pass

        def get_latest_versions(self, name, stages):
            raise MlflowException(f"Registered Model with name={name} not found", error_code=RESOURCE_DOES_NOT_EXIST)

    monkeypatch.setattr(mlflow, "MlflowClient", Gone)

    assert load_detector(settings) is None
    assert not (Path(settings.model_cache_dir) / "nyamnyam-vision-detector").exists()
