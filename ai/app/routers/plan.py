"""주간 목표 칼로리 조정 라우터(S15P31E101-496, REQ-COACH-14). Spring `infrastructure/ai`만 호출한다."""

from fastapi import APIRouter

from app.schemas.plan import WeeklyAdjustRequest, WeeklyAdjustResponse
from app.services import adjust_service

router = APIRouter(prefix="/ai/plan", tags=["AI Plan"])


@router.post(
    "/weekly-adjust",
    response_model=WeeklyAdjustResponse,
    summary="주간 목표 칼로리 조정: 기록으로 소모 칼로리를 추정해 새 목표와 근거를 돌려준다",
)
def weekly_adjust(request: WeeklyAdjustRequest) -> WeeklyAdjustResponse:
    """기록이 기준보다 적으면 HELD로 이전 목표와 추정을 그대로 돌려준다. 저장은 Spring이 한다."""
    return adjust_service.weekly_adjust(request)
