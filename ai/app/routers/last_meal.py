"""Spring 내부 호출용 마지막 끼니 추천 엔드포인트."""

from fastapi import APIRouter
from fastapi.responses import JSONResponse

from app.schemas.common import ErrorResponse
from app.schemas.last_meal import LastMealRequest, LastMealResponse
from app.services import claude_service, last_meal_service

router = APIRouter(prefix="/ai/last-meal", tags=["AI Last Meal"])
FAILURE_DETAIL = "마지막 끼니 추천을 만들지 못했습니다."
CONFIG_FAILURE_DETAIL = "마지막 끼니 추천 설정을 확인해 주세요."


@router.post(
    "",
    response_model=LastMealResponse,
    responses={502: {"model": ErrorResponse}, 503: {"model": ErrorResponse}},
    summary="마지막 끼니: 서버가 계산한 구성 중 가장 자연스러운 선택지 ID",
)
async def recommend(request: LastMealRequest) -> LastMealResponse | JSONResponse:
    try:
        return await last_meal_service.get_recommender().recommend(request)
    except claude_service.ClaudeConfigError:
        return JSONResponse(status_code=503, content={"detail": CONFIG_FAILURE_DETAIL})
    except last_meal_service.LastMealGenerationError:
        return JSONResponse(status_code=502, content={"detail": FAILURE_DETAIL})
