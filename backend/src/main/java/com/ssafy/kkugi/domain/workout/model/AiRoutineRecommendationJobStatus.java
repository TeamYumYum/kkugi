package com.ssafy.kkugi.domain.workout.model;

/** AI 루틴 추천 작업의 상태(S15P31E101-807). 진행 중은 회원마다 하나뿐이다. */
public enum AiRoutineRecommendationJobStatus {
    /** 등록되어 워커를 기다린다. */
    PENDING,
    /** 워커가 임대를 쥐고 실행한다. 임대가 끝나면 다른 워커가 이어받는다. */
    RUNNING,
    /** 추천을 저장하고 끝났다. */
    SUCCEEDED,
    /** 추천 없이 끝났다. 횟수에 세지 않는다. */
    FAILED;

    /** 진행 중이면 참이다. 생성 열 {@code active_member_id}가 같은 기준으로 회원을 채운다. */
    public boolean isActive() {
        return this == PENDING || this == RUNNING;
    }
}
