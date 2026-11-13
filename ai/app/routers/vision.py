import logging

from fastapi import APIRouter, File, Form, UploadFile
from fastapi.responses import JSONResponse

from app.schemas.common import ErrorResponse
from app.schemas.vision import VisionCandidate, VisionModelInfo, VisionResponse
from app.services import vision_service

router = APIRouter(prefix="/ai/vision", tags=["AI Vision"])
logger = logging.getLogger("ai.vision")

MAX_IMAGE_BYTES = 10 * 1024 * 1024


@router.post(
    "",
    response_model=VisionResponse,
    responses={400: {"model": ErrorResponse}, 500: {"model": ErrorResponse}, 503: {"model": ErrorResponse}},
    summary="음식 사진 인식: 사진 전체 음식의 대안 후보 1~3개",
)
def recognize(  # 동기 def: 디코드·추론이 CPU 작업이라 FastAPI 스레드풀에서 돌려 이벤트 루프를 막지 않는다
    image: UploadFile | None = File(None, description="jpeg·png·webp 사진. 최대 10MB, 짧은 변 32px 이상, 비율 8:1 이하. 필수"),
    top_k: int = Form(3, description="후보 수 1~3"),
) -> VisionResponse | JSONResponse:
    """사진 한 장을 받아 음식 후보를 확률 내림차순으로 돌려준다(REQ-MEAL-02). 모델이 없으면 입력과 무관하게 503."""
    if not vision_service.is_ready():
        return JSONResponse(status_code=503, content={"detail": vision_service.not_ready_reason()})
    if image is None:
        return JSONResponse(status_code=400, content={"detail": "image 파일이 필요합니다."})
    if not 1 <= top_k <= vision_service.MAX_CANDIDATES:
        return JSONResponse(status_code=400, content={"detail": f"top_k는 1~{vision_service.MAX_CANDIDATES}이어야 합니다."})
    data = image.file.read(MAX_IMAGE_BYTES + 1)
    if len(data) > MAX_IMAGE_BYTES:
        return JSONResponse(status_code=400, content={"detail": "이미지는 10MB 이하여야 합니다."})
    if not data:
        return JSONResponse(status_code=400, content={"detail": "이미지가 비어 있습니다."})
    try:
        candidates = vision_service.predict(data, top_k)
        model = vision_service.current_model()
        assert model is not None
        return VisionResponse(
            model=VisionModelInfo(name=model.name, version=model.version, stage=model.stage),
            candidates=[
                VisionCandidate(rank=c.rank, code=c.food.code, name=c.food.name, confidence=round(c.confidence, 4))
                for c in candidates
            ],
        )
    except vision_service.ImageDimensionError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except vision_service.ImageDecodeError:
        return JSONResponse(status_code=400, content={"detail": "이미지를 열 수 없습니다(jpeg·png·webp만 지원)."})
    except Exception:  # noqa: BLE001 - 추론 내부 오류 본문은 밖으로 내보내지 않는다(API 규약 12장)
        logger.exception("Vision 추론 실패")
        return JSONResponse(status_code=500, content={"detail": "Vision 추론에 실패했습니다."})
