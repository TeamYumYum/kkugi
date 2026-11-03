"""주간 리포트 코멘트 라우터(S15P31E101-459, REQ-COACH-09). Spring `infrastructure/ai`만 호출한다."""

from fastapi import APIRouter
from fastapi.responses import JSONResponse

from app.schemas.common import ErrorResponse
from app.schemas.weekly_report import WeeklyReportCommentRequest, WeeklyReportCommentResponse
from app.services import weekly_report_service

router = APIRouter(prefix="/ai/weekly-report", tags=["AI Weekly Report"])

# 실패 응답 본문. Claude 오류나 응답 내용을 담지 않는다(API 규약 12장)
FAILURE_DETAIL = "주간 리포트 코멘트를 만들지 못했습니다."


@router.post(
    "/comment",
    response_model=WeeklyReportCommentResponse,
    responses={502: {"model": ErrorResponse}},
    summary="주간 리포트 코멘트: 숫자 없는 해요체 두 문장 이하",
)
async def comment(request: WeeklyReportCommentRequest) -> WeeklyReportCommentResponse | JSONResponse:
    """지난주 숫자와 라벨로 코멘트 문장을 만든다. 규칙에 맞는 문장을 만들지 못하면 502다.

    502를 받으면 Spring이 정해 둔 문구로 리포트를 저장한다(REQ-COACH-15).
    """
    try:
        text = await weekly_report_service.generate_comment(request)
    except weekly_report_service.CommentGenerationError:
        return JSONResponse(status_code=502, content={"detail": FAILURE_DETAIL})
    return WeeklyReportCommentResponse(comment=text)
