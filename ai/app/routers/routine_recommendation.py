"""Spring 내부 호출용 설문 기반 AI 루틴 추천 엔드포인트(REQ-WORKOUT-01)."""

from fastapi import APIRouter
from fastapi.responses import JSONResponse

from app.schemas.common import ErrorResponse
from app.schemas.routine_recommendation import AiRoutineRecommendationRequest, AiRoutineRecommendationResponse
from app.services import claude_service, routine_recommendation_service

router = APIRouter(prefix="/ai/routine", tags=["AI Routine"])
FAILURE_DETAIL = "루틴 추천을 만들지 못했습니다."
CONFIG_FAILURE_DETAIL = "루틴 추천 설정을 확인해 주세요."


@router.post(
    "/recommendation",
    response_model=AiRoutineRecommendationResponse,
    responses={502: {"model": ErrorResponse}, 503: {"model": ErrorResponse}},
    summary="설문과 후보 운동으로 한 주 루틴 추천",
)
async def recommend(request: AiRoutineRecommendationRequest) -> AiRoutineRecommendationResponse | JSONResponse:
    try:
        return await routine_recommendation_service.get_recommender().recommend(request)
    except claude_service.ClaudeConfigError:
        return JSONResponse(status_code=503, content={"detail": CONFIG_FAILURE_DETAIL})
    except routine_recommendation_service.RoutineRecommendationError:
        return JSONResponse(status_code=502, content={"detail": FAILURE_DETAIL})
