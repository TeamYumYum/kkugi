"""음식 사진 인식 서비스(S15P31E101-88).

기동 시 model_loader가 고른 모델(`LoadedModel.path` = 캐시 `current/`)에서 `model.onnx`·`classes.json`·`preprocess.json`을 찾아
onnxruntime 세션을 한 번 만들고 재사용한다. 세 파일이 없으면 "서빙 불가"로 두고 라우터가 503을 낸다.
학습 산출물 규약은 `ml/training/README.md`, 전처리는 `vision_preprocess.py`.
"""

from __future__ import annotations

import io
import json
import logging
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from PIL import Image, UnidentifiedImageError

from app.model_loader import LoadedModel
from app.services.vision_preprocess import Preprocess

logger = logging.getLogger("ai.vision_service")

ARTIFACT_FILES = ("model.onnx", "classes.json", "preprocess.json")
MAX_CANDIDATES = 3

# 입력 치수 한계. 1×N 같은 극단 비율은 몇 KB로도 리사이즈 단계에서 CPU·메모리를 폭발시키므로(리뷰 B F1) 디코드 직후 거른다.
MIN_SIDE_PX = 32
MAX_ASPECT_RATIO = 8.0
MAX_PIXELS = 50_000_000


class ImageDecodeError(ValueError):
    """업로드된 바이트가 이미지가 아니거나 열 수 없다."""


class ImageDimensionError(ValueError):
    """이미지는 열리지만 치수가 서빙 한계를 벗어난다(너무 작음, 극단 비율, 너무 큼)."""


def check_dimensions(width: int, height: int) -> None:
    if width < MIN_SIDE_PX or height < MIN_SIDE_PX:
        raise ImageDimensionError(f"이미지가 너무 작습니다({width}×{height}). 짧은 변 {MIN_SIDE_PX}px 이상이어야 합니다.")
    if width * height > MAX_PIXELS:
        raise ImageDimensionError(f"이미지가 너무 큽니다({width}×{height}). {MAX_PIXELS // 1_000_000}MP 이하여야 합니다.")
    if max(width, height) / min(width, height) > MAX_ASPECT_RATIO:
        raise ImageDimensionError(f"가로세로 비율이 너무 큽니다({width}×{height}). {MAX_ASPECT_RATIO:.0f}:1 이하여야 합니다.")


@dataclass(frozen=True)
class FoodClass:
    """classes.json의 분류 하나. 학습 산출물에 있는 serving_g·nutrition은 읽지 않는다(영양은 Meal 음식 목록이 기준, Q-MEAL-05)."""

    index: int
    code: str
    name: str


@dataclass
class Candidate:
    rank: int
    food: FoodClass
    confidence: float


class VisionModel:
    """모델 폴더 하나를 연 추론기."""

    def __init__(self, folder: Path):
        import onnxruntime as ort

        self.folder = folder
        self.preprocess = Preprocess.from_json(json.loads((folder / "preprocess.json").read_text(encoding="utf-8")))
        raw = json.loads((folder / "classes.json").read_text(encoding="utf-8"))
        if not isinstance(raw, list) or not raw:
            raise ValueError("classes.json이 비어 있거나 목록이 아니다")
        self.classes = [FoodClass(int(c["index"]), str(c["code"]), str(c["name"])) for c in sorted(raw, key=lambda c: c["index"])]
        if [c.index for c in self.classes] != list(range(len(self.classes))):
            raise ValueError("classes.json의 index가 0부터 연속이 아니다")
        names = [c.name for c in self.classes]
        if len(set(names)) != len(names):  # 응답 계약: 후보 이름은 반복되지 않고, Meal은 이름으로 음식을 찾는다
            raise ValueError("classes.json에 같은 음식 이름이 둘 이상 있다")
        if any(s == 0 for s in self.preprocess.std):
            raise ValueError("preprocess.json의 std에 0이 있다")
        self.session = ort.InferenceSession(str(folder / "model.onnx"), providers=["CPUExecutionProvider"])
        self.input_name = self.session.get_inputs()[0].name
        out_shape = self.session.get_outputs()[0].shape  # 예: [None, 400] 또는 ['batch', 400]
        n_out = out_shape[-1] if out_shape and isinstance(out_shape[-1], int) else None
        if n_out is not None and n_out != len(self.classes):
            raise ValueError(f"모델 출력 {n_out}개와 classes.json {len(self.classes)}개가 다르다")

    def predict(self, image_bytes: bytes, top_k: int = MAX_CANDIDATES) -> list[Candidate]:
        try:
            with Image.open(io.BytesIO(image_bytes)) as im:
                check_dimensions(*im.size)  # 디코드(resize) 전에 치수부터 거른다
                x = self.preprocess(im)
        except ImageDimensionError:
            raise
        except Image.DecompressionBombError as exc:
            raise ImageDimensionError(f"이미지가 너무 큽니다. {MAX_PIXELS // 1_000_000}MP 이하여야 합니다.") from exc
        except (UnidentifiedImageError, OSError, ValueError) as exc:
            raise ImageDecodeError(str(exc)) from exc
        logits = self.session.run(None, {self.input_name: x})[0][0].astype(np.float64)
        logits -= logits.max()
        proba = np.exp(logits)
        proba /= proba.sum()
        k = max(1, min(top_k, MAX_CANDIDATES, len(self.classes)))
        order = np.argsort(-proba)[:k]
        return [Candidate(rank=i + 1, food=self.classes[int(idx)], confidence=float(proba[idx])) for i, idx in enumerate(order)]


def _candidate_dirs(root: Path) -> list[Path]:
    """캐시 폴더 자신과 한 단계 아래 폴더. MLflow가 `model/` 아래로 내려줄 수 있다."""
    if not root.is_dir():
        return []
    return [root, *sorted(p for p in root.iterdir() if p.is_dir())]


def find_artifact_dir(root: Path) -> Path | None:
    for candidate in _candidate_dirs(root):
        if all((candidate / f).exists() for f in ARTIFACT_FILES):
            return candidate
    return None


def missing_artifacts(root: Path) -> list[str]:
    dirs = _candidate_dirs(root)
    if not dirs:
        return list(ARTIFACT_FILES)
    best = next((d for d in dirs if (d / "model.onnx").exists()), dirs[0])
    return [f for f in ARTIFACT_FILES if not (best / f).exists()]


_model: LoadedModel | None = None
_vision: VisionModel | None = None
_load_error: str | None = None


def set_model(model: LoadedModel | None) -> None:
    """기동 시 호출. 아티팩트가 불완전하거나 열 수 없어도 예외를 올리지 않고 사유만 남긴다."""
    global _model, _vision, _load_error
    _model, _vision, _load_error = model, None, None
    if model is None:
        return
    folder = find_artifact_dir(Path(model.path))
    if folder is None:
        _load_error = f"모델 아티팩트가 불완전합니다(없는 파일: {missing_artifacts(Path(model.path))})"
        logger.warning("%s: %s", model.path, _load_error)
        return
    try:
        _vision = VisionModel(folder)
        logger.info("Vision 모델 준비: %s v%s, 클래스 %d, 입력 %dpx", model.name, model.version, len(_vision.classes),
                    _vision.preprocess.input_size)
    except Exception as exc:  # noqa: BLE001 - 깨진 모델이 서버 기동을 막지 않게 한다
        _load_error = f"모델을 열지 못했습니다: {type(exc).__name__}"
        logger.exception("Vision 모델 로드 실패")


def current_model() -> LoadedModel | None:
    return _model


def is_ready() -> bool:
    return _vision is not None


def not_ready_reason() -> str:
    if _model is None:
        return "Vision 모델이 로드되지 않았습니다(MLflow 레지스트리·로컬 캐시 모두 없음)."
    return _load_error or "Vision 모델을 쓸 수 없습니다."


def predict(image_bytes: bytes, top_k: int) -> list[Candidate]:
    if _vision is None:
        raise RuntimeError(not_ready_reason())
    return _vision.predict(image_bytes, top_k)
