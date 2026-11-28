package com.ssafy.kkugi.domain.workout.application;

/**
 * 등록이 커밋된 뒤 같은 JVM의 워커를 깨우는 신호(S15P31E101-807). 워커가 꺼진 서버에는 구현이 없다. 신호를 놓쳐도 워커의 주기 조회가 작업을 줍는다. 구현은
 * 오래 막지 않아야 한다.
 */
public interface AiRoutineRecommendationWakeup {
    void wake();
}
