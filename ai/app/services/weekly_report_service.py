"""주간 리포트 코멘트 문장 생성(S15P31E101-459, REQ-COACH-09, Q-COACH-14).

Spring이 계산한 숫자와 라벨로 프롬프트를 만들고 `claude_service.call_claude`로 문장을 받는다.
문장 규칙(숫자 없음, 두 문장 이하, 120자 이하)을 어기면 한 번 다시 만든다. 또 어기면 실패로 본다.
실패하면 Spring이 정해 둔 문구로 저장한다(REQ-COACH-15). 정해 둔 문구는 Spring에만 둔다.
"""

import json
import logging
import re

from app.server_config import Settings, load_settings
from app.schemas.weekly_report import WeeklyReportCommentRequest
from app.services import claude_service

logger = logging.getLogger("ai.weekly_report")

MAX_CHARS = 120
MAX_SENTENCES = 2
MAX_TOKENS = 300
ATTEMPTS = 2

# mock 모드 문장. `call_claude`의 공통 mock 문구는 리포트 문장으로 어색해서 따로 둔다. 숫자를 쓰지 않는다.
MOCK_COMMENT = "지난주에도 꾸준히 기록해 주셔서 고마워요. 이번 주도 한 끼씩 차근차근 챙겨 봐요."

# ASCII 숫자와 전각 숫자. 한글 수사(하나, 둘)는 막지 않는다. 화면 숫자와 어긋날 위험이 낮기 때문이다.
_DIGITS = re.compile(r"[0-9０-９]")
# 문장 끝: 마침표·물음표·느낌표(전각 포함). 연달아 오면 하나로 센다.
_SENTENCE_END = re.compile(r"[.!?。！？]+")


class CommentGenerationError(RuntimeError):
    """규칙에 맞는 문장을 만들지 못했다. 메시지에 Claude 응답이나 오류 본문을 담지 않는다."""


def violation(comment: str) -> str | None:
    """문장 규칙을 어긴 이유를 돌려준다. 어기지 않았으면 None."""
    if not comment:
        return "empty"
    if _DIGITS.search(comment):
        return "digits"
    if len(comment) > MAX_CHARS:
        return "too_long"
    sentences = [part for part in _SENTENCE_END.split(comment) if part.strip()]
    if len(sentences) > MAX_SENTENCES:
        return "too_many_sentences"
    return None


def build_prompt(request: WeeklyReportCommentRequest) -> str:
    facts = json.dumps(request.model_dump(), ensure_ascii=False)
    return (
        "너는 식단·운동 기록 앱 '꾸기'의 코치다. 아래 JSON은 회원의 지난주 요약이다.\n"
        "라벨(level, trend, weakest)이 칭찬할지 격려할지를 정한다. 숫자는 정도를 가늠하는 데만 쓴다.\n"
        "healthGoal이 LOSE면 체중 DOWN, GAIN이면 UP, MAINTAIN이면 FLAT을 좋은 변화로 본다.\n"
        "firstWeek가 true면 처음 시작한 주라는 점을 반영한다. NO_RECORD·NO_GOAL 항목은 기록을 시작하도록 부드럽게 권한다.\n"
        "규칙:\n"
        "- 숫자(아라비아 숫자)를 절대 쓰지 않는다. 퍼센트, kcal, kg, 횟수, 날짜도 숫자로 쓰지 않는다.\n"
        "- 수량·비율을 한글 수(예: 세 번, 칠십 퍼센트)로도 쓰지 않는다. 많다·조금 부족하다처럼 정도로만 말한다.\n"
        f"- 해요체로 {MAX_SENTENCES}문장 이하, 공백 포함 {MAX_CHARS}자 이하로 쓴다.\n"
        "- 잘한 점 한 가지를 칭찬하고, 다음 주에 해 볼 일 한 가지를 제안한다.\n"
        "- 질병 진단이나 약, 극단적인 식단을 권하지 않는다.\n"
        "- 문장만 출력한다. 따옴표, 머리말, 목록 기호를 붙이지 않는다.\n"
        f"요약: {facts}"
    )


async def generate_comment(request: WeeklyReportCommentRequest, settings: Settings | None = None) -> str:
    settings = settings or load_settings()
    if settings.claude_mock:
        return MOCK_COMMENT

    prompt = build_prompt(request)
    reason = None
    for attempt in range(1, ATTEMPTS + 1):
        try:
            raw = await claude_service.call_claude(
                prompt,
                max_tokens=MAX_TOKENS,
                log_context={"operation": "weekly_report_comment"},
                settings=settings,
            )
        except Exception as exc:  # noqa: BLE001 - 시간 초과·HTTP 오류 모두 실패로 바꾼다
            logger.warning("주간 리포트 코멘트 Claude 호출 실패: %s", type(exc).__name__)
            raise CommentGenerationError("claude_call_failed") from exc
        comment = raw.strip().strip('"').strip()
        reason = violation(comment)
        if reason is None:
            return comment
        # 응답 본문은 로그에 남기지 않는다. 이유와 시도 횟수만 남긴다
        logger.info("주간 리포트 코멘트 규칙 위반: reason=%s attempt=%d", reason, attempt)
    raise CommentGenerationError(f"rule_violation:{reason}")
