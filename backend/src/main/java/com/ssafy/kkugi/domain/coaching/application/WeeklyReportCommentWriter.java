package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.DietLevel;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Macro;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WeightTrend;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WorkoutLevel;
import java.math.BigDecimal;

/**
 * 주간 리포트 코멘트를 받는 포트(S15P31E101-460 D6, ADR-0021). 구현은 {@code infrastructure/ai}가 FastAPI {@code
 * POST /ai/weekly-report/comment}(S15P31E101-459)로 한다. 숫자 검사는 FastAPI가 하고, 이 포트는 문장을 받지 못하면 {@link
 * CommentFailure}를 던진다.
 */
public interface WeeklyReportCommentWriter {

    /** 숫자 없는 코멘트 문장을 돌려준다. 받지 못하면 {@link CommentFailure}를 던진다. */
    String write(Request request);

    /** FastAPI 요청 본문(459 플랜 D3, 460 플랜 D4). 필드 이름이 그대로 JSON 이름이 된다. 이름 같은 개인 정보는 싣지 않는다. */
    record Request(
            int periodDays,
            boolean firstWeek,
            HealthGoal healthGoal,
            Diet diet,
            Nutrients nutrients,
            Workout workout,
            Weight weight) {}

    record Diet(
            int loggedDays,
            int achievedDays,
            Integer avgIntakeKcal,
            Integer avgTargetKcal,
            DietLevel level) {}

    record Nutrients(
            BigDecimal carbRate, BigDecimal proteinRate, BigDecimal fatRate, Macro weakest) {}

    record Workout(Integer countedCount, Integer targetCount, WorkoutLevel level) {}

    record Weight(BigDecimal firstKg, BigDecimal lastKg, BigDecimal changeKg, WeightTrend trend) {}

    /** 코멘트를 받지 못했다. 시간 초과, 연결 실패, FastAPI 오류, 해석할 수 없는 응답을 모두 담는다. 원인 본문은 싣지 않는다. */
    class CommentFailure extends RuntimeException {

        public CommentFailure(String reason) {
            super(reason);
        }
    }
}
