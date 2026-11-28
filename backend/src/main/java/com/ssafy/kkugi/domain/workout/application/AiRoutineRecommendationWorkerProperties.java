package com.ssafy.kkugi.domain.workout.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * AI 루틴 추천 워커 설정 {@code kkugi.worker.ai-routine.*}(S15P31E101-807 플랜 결정 7·11). 값은 시작값이고 강제 종료 실험의
 * 결과로 다시 정한다.
 *
 * @param enabled 이 서버에서 워커를 돌릴지. 끄면 등록만 받고 실행은 다른 서버의 워커가 한다
 * @param executorSize 동시에 실행하는 작업 수의 상한. AI 대기가 요청 스레드와 DB 연결을 빼앗지 않게 한다
 * @param lease 임대 길이. AI 읽기 제한 55초보다 길어야 한다
 * @param pollInterval 주기 조회 간격. 등록 신호를 놓친 작업과 다른 서버의 작업을 줍는다
 * @param shutdownGrace 종료 때 진행 중 작업을 기다리는 시간. 운영 배포의 강제 종료(35초)보다 짧아야 한다
 */
@ConfigurationProperties("kkugi.worker.ai-routine")
public record AiRoutineRecommendationWorkerProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("4") int executorSize,
        @DefaultValue("90s") Duration lease,
        @DefaultValue("1s") Duration pollInterval,
        @DefaultValue("20s") Duration shutdownGrace) {

    public AiRoutineRecommendationWorkerProperties {
        if (executorSize < 1
                || lease == null
                || lease.isNegative()
                || lease.isZero()
                || pollInterval == null
                || pollInterval.isNegative()
                || pollInterval.isZero()
                || shutdownGrace == null
                || shutdownGrace.isNegative()) {
            throw new IllegalArgumentException("kkugi.worker.ai-routine 설정이 올바르지 않다");
        }
    }
}
