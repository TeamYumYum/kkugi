package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.LastMealRecommendationRepository;
import com.ssafy.kkugi.domain.coaching.model.LastMealRecommendationStatus;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 마지막 끼니 추천 관리자 수동 실행(S15P31E101-671). 기준 시각(17:00)을 기다리지 않고 한 회원의 오늘 추천을 지금 만들고 알림을 보낸다. 낮에 열리는
 * 발표의 라이브 시연과 리허설, 실서버 확인용이다. backend 서버는 운영 겸용 한 대뿐이라 시연·확인하는 동안만 켠다(D2, 배포 Runbook).
 *
 * <p>순서는 조건 확인 → 기존 추천 지우기 → 배치와 같은 첫 생성이다(D4·D5). 조건이 맞지 않으면 아무것도 지우지 않고 409다(D7). 단계마다 따로 커밋하고,
 * AI 호출은 배치처럼 트랜잭션 밖에서 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LastMealManualRunService {
    private final CoachingPlanRepository plans;
    private final LastMealBatch batch;
    private final LastMealWriter writer;
    private final LastMealRecommendationRepository recommendations;
    private final LastMealProperties properties;
    private final CoachingToday today;

    /**
     * 실행 결과. 음식 이름은 싣지 않는다(D6). 내용은 대상 회원이 앱에서 본다.
     *
     * @param status RECOMMENDED는 음식 추천, GOAL_MET은 목표 채움(알림 없음), RETRY_PENDING은 AI 실패나 통과·근접 후보
     *     없음이다(D8). AI 실패는 다시 부르면 되고, 후보 없음은 식사 기록이 바뀌어야 달라진다(리뷰 U3)
     * @param notified 알림 발송을 요청했는가. 기기에 실제로 갔는지는 뜻하지 않는다
     */
    public record Result(
            long memberId, LocalDate date, LastMealRecommendationStatus status, boolean notified) {}

    public Result run(long memberId) {
        LocalDate date = today.get();
        CoachingPlan plan =
                plans.findByMemberIdAndEndedOnIsNull(memberId)
                        .filter(p -> p.isOpenOn(date))
                        .orElseThrow(() -> conflict("열린 코칭 계획이 없는 회원이다"));
        batch.check(plan, date).ifPresent(skip -> fail(memberId, skip));
        if (!writer.deleteForRerun(memberId, date)) {
            throw conflict("다시 추천이 진행 중이다. 끝난 뒤 다시 부른다");
        }
        // 여기부터 실패하면 오늘 추천이 지워진 채 남는다. 같은 요청을 다시 부르면 복구된다(리뷰 U1, 520 리뷰 X3과 같은 처리)
        Optional<LastMealBatch.Skip> skip;
        try {
            skip = batch.first(plan, date);
        } catch (RuntimeException e) {
            log.error(
                    "마지막 끼니 수동 실행: 지운 뒤 다시 만들지 못했다. 같은 요청을 다시 부른다. memberId={}, date={}",
                    memberId,
                    date,
                    e);
            throw e;
        }
        if (skip.isPresent()) {
            log.error(
                    "마지막 끼니 수동 실행: 지운 뒤 조건이 바뀌어 다시 만들지 못했다. memberId={}, date={}, reason={}",
                    memberId,
                    date,
                    skip.get());
            fail(memberId, skip.get());
        }
        var saved =
                recommendations
                        .findByMemberIdAndRecommendationDate(memberId, date)
                        .orElseThrow(
                                () -> {
                                    log.error(
                                            "마지막 끼니 수동 실행: 지운 뒤 추천을 저장하지 못했다. 같은 요청을 다시 부른다. memberId={}, date={}",
                                            memberId,
                                            date);
                                    return conflict("추천을 저장하지 못했다. 다시 부른다");
                                });
        boolean notified = saved.getNotifiedAt() != null;
        log.info(
                "마지막 끼니 수동 실행 끝. memberId={}, date={}, status={}, notified={}",
                memberId,
                date,
                saved.getStatus(),
                notified);
        return new Result(memberId, date, saved.getStatus(), notified);
    }

    private void fail(long memberId, LastMealBatch.Skip skip) {
        log.info("마지막 끼니 수동 실행 거절. memberId={}, reason={}", memberId, skip);
        throw conflict(
                switch (skip) {
                    case NOT_TODAY -> "오늘 날짜가 아니다";
                    case ALREADY_EXISTS -> "다른 실행이 먼저 만들었다. 다시 부른다";
                    case NO_DAILY_GOAL -> "오늘 하루 목표가 없다";
                    case NO_MEAL_TODAY -> "오늘 기록한 식사가 없다. 식사를 한 번 이상 기록한 뒤 부른다";
                    case EVENING_MEAL_EATEN ->
                            "기준 시각(" + properties.startTime() + ") 이후 먹은 식사가 있어 추천이 숨겨진다";
                    case OVER_LIMIT ->
                            "남은 열량이 "
                                    + properties.maxRemainingKcal()
                                    + "kcal을 넘는다. 식사를 더 기록한 뒤 부른다";
                });
    }

    private static BusinessException conflict(String message) {
        return new BusinessException(ErrorCode.CONFLICT, message);
    }
}
