"""음식 사진 인식 서비스(S15P31E101-88).

기동 시 model_loader가 고른 모델(`LoadedModel.path` = 캐시 `current/`)에서 `model.onnx`·`classes.json`·`preprocess.json`을 찾아
onnxruntime 세션을 한 번 만들고 재사용한다. 세 파일이 없으면 "서빙 불가"로 두고 라우터가 503을 낸다.
학습 산출물 규약은 `ml/training/README.md`, 전처리는 `vision_preprocess.py`.
"""

from __future__ import annotations

import io
import json
import logging
import threading
import time
from contextlib import contextmanager
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from PIL import Image, UnidentifiedImageError

from app.model_loader import LoadedModel
from app.services import vision_detect
from app.services.vision_detect import Detector
from app.services.vision_preprocess import _ORIENTATION, _TRANSPOSE, Preprocess

logger = logging.getLogger("ai.vision_service")

ARTIFACT_FILES = ("model.onnx", "classes.json", "preprocess.json")
MAX_CANDIDATES = 3

# 입력 치수 한계. 1×N 같은 극단 비율은 몇 KB로도 리사이즈 단계에서 CPU·메모리를 폭발시키므로(리뷰 B F1) 디코드 직후 거른다.
MIN_SIDE_PX = 32
MAX_ASPECT_RATIO = 8.0
MAX_PIXELS = 50_000_000

# 탐지 경로의 시간 예산(S15P31E101-661). Spring의 vision 읽기 제한은 10초이고 제품 기준도 서버 p95 10초다.
# 업로드·저장·음식 연결 몫 3초를 남긴다. 크롭을 더 분류하면 마감을 넘을 것 같을 때 남은 상자를 버린다.
# 마감은 크롭을 더 시작할지 정하는 기준이다. 탐지 자체가 느리거나 폴백 분류가 붙으면 응답은 마감을 넘을 수 있다.
DEADLINE_SECONDS = 7.0
INITIAL_CROP_SECONDS = 1.0
CROP_ESTIMATE_FACTOR = 1.2
DETECT_DECODE_SIDE = 1536
_UNDO_TRANSPOSE = {
    Image.Transpose.ROTATE_90: Image.Transpose.ROTATE_270,
    Image.Transpose.ROTATE_270: Image.Transpose.ROTATE_90,
}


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


@dataclass
class Region:
    """인식 영역 하나. `box`는 정방향 사진 기준 (x, y, width, height) 0~1이고, 사진 전체 영역이면 없다."""

    box: tuple[float, float, float, float] | None
    candidates: list[Candidate]


@contextmanager
def _decode_errors():
    try:
        yield
    except ImageDimensionError:
        raise
    except Image.DecompressionBombError as exc:
        raise ImageDimensionError(f"이미지가 너무 큽니다. {MAX_PIXELS // 1_000_000}MP 이하여야 합니다.") from exc
    except (UnidentifiedImageError, OSError, ValueError) as exc:
        raise ImageDecodeError(str(exc)) from exc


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
        options = ort.SessionOptions()
        options.intra_op_num_threads = vision_detect.INTRA_OP_THREADS
        options.inter_op_num_threads = 1
        self.session = ort.InferenceSession(str(folder / "model.onnx"), sess_options=options, providers=["CPUExecutionProvider"])
        self.input_name = self.session.get_inputs()[0].name
        out_shape = self.session.get_outputs()[0].shape  # 예: [None, 400] 또는 ['batch', 400]
        n_out = out_shape[-1] if out_shape and isinstance(out_shape[-1], int) else None
        if n_out is not None and n_out != len(self.classes):
            raise ValueError(f"모델 출력 {n_out}개와 classes.json {len(self.classes)}개가 다르다")

    def predict(self, image_bytes: bytes, top_k: int = MAX_CANDIDATES) -> list[Candidate]:
        with _decode_errors(), Image.open(io.BytesIO(image_bytes)) as im:
            check_dimensions(*im.size)  # 디코드(resize) 전에 치수부터 거른다
            x = self.preprocess(im)
        return self._rank(x, top_k)

    def classify(self, im: Image.Image, top_k: int = MAX_CANDIDATES) -> list[Candidate]:
        """이미 연 사진이나 크롭을 분류한다."""
        return self._rank(self.preprocess(im), top_k)

    def _rank(self, x: np.ndarray, top_k: int) -> list[Candidate]:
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


_detector_model: LoadedModel | None = None
_detector: Detector | None = None
# 탐지 경로는 2 vCPU에서 수 초를 쓴다. 둘이 겹치면 둘 다 Spring의 읽기 제한을 넘으므로 한 번에 하나만 돌린다.
_detect_lock = threading.Lock()
_clock = time.monotonic


def set_detector(model: LoadedModel | None) -> None:
    """기동 시 호출. 탐지 모델이 없거나 깨져도 분류는 그대로 서빙한다."""
    global _detector_model, _detector
    _detector_model, _detector = model, None
    if model is None:
        return
    folder = next(
        (d for d in _candidate_dirs(Path(model.path)) if all((d / f).exists() for f in vision_detect.ARTIFACT_FILES)), None
    )
    if folder is None:
        logger.warning("%s: 탐지 모델 아티팩트가 불완전하다. 탐지를 끈다.", model.path)
        return
    try:
        _detector = Detector(folder)
        logger.info("탐지 모델 준비: %s v%s, 임계 %.2f, 상한 %d", model.name, model.version, _detector.config.threshold,
                    _detector.config.max_boxes)
    except Exception:  # noqa: BLE001 - 깨진 탐지 모델이 서버 기동을 막지 않게 한다
        logger.exception("탐지 모델 로드 실패. 탐지를 끈다.")


def current_detector() -> LoadedModel | None:
    return _detector_model


def detector_ready() -> bool:
    return _detector is not None


def _open_upright(image_bytes: bytes) -> tuple[Image.Image, Image.Transpose | None]:
    """정방향 RGB 사진과, 크롭을 분류기가 보는 방향으로 되돌릴 변환(필요 없으면 None)."""
    assert _vision is not None
    with _decode_errors(), Image.open(io.BytesIO(image_bytes)) as im:
        check_dimensions(*im.size)
        transpose = _TRANSPOSE.get(im.getexif().get(_ORIENTATION, 1))
        # draft는 두 변이 모두 요청 크기 이상으로 남는 축소만 고른다. 긴 변 기준으로 맞춘 크기를 요청해야 12MP 사진이 줄어든다
        scale = DETECT_DECODE_SIDE / max(im.size)
        im.draft("RGB", (max(1, int(im.width * scale)), max(1, int(im.height * scale))))
        decoded = im.convert("RGB")
    # EXIF를 떼어 낸 새 사진으로 옮긴다. 방향 값이 남으면 크롭을 받은 분류기 전처리가 한 번 더 돌린다
    upright = Image.new("RGB", decoded.size)
    upright.paste(decoded)
    if transpose is None:
        return upright, None
    upright = upright.transpose(transpose)
    # 분류기가 EXIF를 적용하지 않고 학습됐으면 크롭도 원본 방향으로 넣어야 사진 전체 분류와 같은 방향이 된다
    undo = None if _vision.preprocess.exif_transpose else _UNDO_TRANSPOSE.get(transpose, transpose)
    return upright, undo


def _detected_regions(image_bytes: bytes, top_k: int, started: float) -> tuple[list[Region], dict]:
    assert _vision is not None and _detector is not None
    t0 = _clock()
    upright, undo = _open_upright(image_bytes)
    dets = _detector.detect(upright)
    # detect_ms에는 사진 디코드가 들어 있다
    stats = {"boxes": len(dets), "detect_ms": round((_clock() - t0) * 1000), "classify_ms": 0, "fallback": None}
    if len(dets) <= 1:  # 음식 하나짜리 사진은 지금처럼 사진 전체를 분류한다
        stats["fallback"] = "boxes_le_1"
        return [], stats
    regions: list[Region] = []
    slowest = 0.0
    for det in dets:
        estimate = max(INITIAL_CROP_SECONDS, slowest * CROP_ESTIMATE_FACTOR)
        if _clock() - started + estimate > DEADLINE_SECONDS:
            stats["fallback"] = "deadline"
            break
        t1 = _clock()
        try:
            crop = upright.crop(vision_detect.crop_rect(det, upright.size, _detector.config.crop_margin))
            if undo is not None:
                crop = crop.transpose(undo)
            candidates = _vision.classify(crop, top_k)
        except Exception:  # noqa: BLE001 - 크롭 하나의 실패로 다른 영역을 버리지 않는다
            logger.warning("크롭 분류 실패. 그 영역만 뺀다.", exc_info=True)
            continue
        finally:
            slowest = max(slowest, _clock() - t1)
        regions.append(Region(vision_detect.normalized_box(det, upright.size), candidates))
    stats["classify_ms"] = round((_clock() - t0) * 1000) - stats["detect_ms"]
    if len(regions) < 2:  # 마감이나 크롭 실패로 하나만 남으면 상자 하나짜리 결과가 된다. 그때도 사진 전체를 분류한다
        stats["fallback"] = stats["fallback"] or "crops_failed"
        return [], stats
    return regions, stats


def recognize(image_bytes: bytes, top_k: int, detect: bool) -> list[Region]:
    """영역 목록을 돌려준다. 탐지를 쓰지 않았거나 쓸 수 없으면 사진 전체 영역 하나다."""
    if _vision is None:
        raise RuntimeError(not_ready_reason())
    started = _clock()
    regions: list[Region] = []
    stats: dict = {"boxes": 0, "detect_ms": 0, "classify_ms": 0, "fallback": None}
    if detect and _detector is not None:
        if _detect_lock.acquire(blocking=False):
            try:
                regions, stats = _detected_regions(image_bytes, top_k, started)
            except (ImageDimensionError, ImageDecodeError):
                raise
            except Exception:  # noqa: BLE001 - 탐지 실패는 사진 전체 분류로 받아 낸다
                logger.exception("탐지 실패. 사진 전체 영역으로 폴백한다.")
                stats["fallback"] = "detector_error"
            finally:
                _detect_lock.release()
        else:
            stats["fallback"] = "busy"
    elif detect:
        stats["fallback"] = "no_detector"
    if not regions:
        regions = [Region(None, _vision.predict(image_bytes, top_k))]
    if detect:
        # 운영 지연을 로그로 확인한다. 사진과 음식 이름은 남기지 않는다
        logger.info("vision detect boxes=%d regions=%d detect_ms=%d classify_ms=%d total_ms=%d fallback=%s", stats["boxes"],
                    len(regions), stats["detect_ms"], stats["classify_ms"], round((_clock() - started) * 1000), stats["fallback"])
    return regions
