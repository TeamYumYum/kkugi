import logging

from fastapi import APIRouter, File, Form, UploadFile
from fastapi.responses import JSONResponse

from app.schemas.common import ErrorResponse
from app.schemas.vision import VisionBox, VisionCandidate, VisionModelInfo, VisionRegion, VisionResponse
from app.services import vision_service

router = APIRouter(prefix="/ai/vision", tags=["AI Vision"])
logger = logging.getLogger("ai.vision")

MAX_IMAGE_BYTES = 10 * 1024 * 1024


def _candidates(candidates: list[vision_service.Candidate]) -> list[VisionCandidate]:
    return [VisionCandidate(rank=c.rank, code=c.food.code, name=c.food.name, confidence=round(c.confidence, 4)) for c in candidates]


@router.post(
    "",
    response_model=VisionResponse,
    response_model_exclude_unset=True,  # detect 없는 응답에 regions·detector 키를 넣지 않는다(옛 응답과 같게)
    responses={400: {"model": ErrorResponse}, 500: {"model": ErrorResponse}, 503: {"model": ErrorResponse}},
    summary="음식 사진 인식: 영역별 음식의 대안 후보 1~3개",
)
def recognize(  # 동기 def: 디코드·추론이 CPU 작업이라 FastAPI 스레드풀에서 돌려 이벤트 루프를 막지 않는다
    image: UploadFile | None = File(None, description="jpeg·png·webp 사진. 최대 10MB, 짧은 변 32px 이상, 비율 8:1 이하. 필수"),
    top_k: int = Form(3, description="후보 수 1~3"),
    detect: bool = Form(False, description="true면 음식 상자를 탐지해 `regions`를 함께 돌려준다"),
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
        regions = vision_service.recognize(data, top_k, detect)
        model = vision_service.current_model()
        assert model is not None
        response = VisionResponse(
            model=VisionModelInfo(name=model.name, version=model.version, stage=model.stage),
            candidates=_candidates(regions[0].candidates),
        )
        if detect:
            response.regions = [
                VisionRegion(
                    region_no=i + 1,
                    box=None if r.box is None else VisionBox(x=r.box[0], y=r.box[1], width=r.box[2], height=r.box[3]),
                    candidates=_candidates(r.candidates),
                )
                for i, r in enumerate(regions)
            ]
            detector = vision_service.current_detector()
            if detector is not None and regions[0].box is not None:
                response.detector = VisionModelInfo(name=detector.name, version=detector.version, stage=detector.stage)
        return response
    except vision_service.ImageDimensionError as exc:
        return JSONResponse(status_code=400, content={"detail": str(exc)})
    except vision_service.ImageDecodeError:
        return JSONResponse(status_code=400, content={"detail": "이미지를 열 수 없습니다(jpeg·png·webp만 지원)."})
    except Exception:  # noqa: BLE001 - 추론 내부 오류 본문은 밖으로 내보내지 않는다(API 규약 12장)
        logger.exception("Vision 추론 실패")
        return JSONResponse(status_code=500, content={"detail": "Vision 추론에 실패했습니다."})
