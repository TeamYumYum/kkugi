package com.nyamnyam.core.workout

/**
 * 오늘 운동을 읽는다(REQ-HOME-07, 플랜 S15P31E101-449 D1). 폰 홈 화면 위젯(`:feature:home`)이 운동 칸에 쓴다.
 * `:feature:workout`이 구현하고 `di/`에서 바인딩한다. feature 사이에 의존을 만들지 않기 위해서다(ADR-0005).
 *
 * 이 폰에 보관한 사본만 읽고 서버를 부르지 않는다. 위젯은 연결이 없어도 그려야 하기 때문이다.
 * 현재 회원의 기록만 본다. 로그아웃 상태면 [TodayWorkout.None]이다. 읽지 못하면 예외를 던질 수 있다
 */
interface TodayWorkoutReader {
    suspend fun read(): TodayWorkout
}

/** 위젯 운동 칸에 보일 오늘 운동(플랜 S15P31E101-449 D2·D3). 진행 중 운동이 오늘 일정보다 앞선다 */
sealed interface TodayWorkout {
    /**
     * 진행 중인 운동이 있다.
     *
     * @property name 시작한 루틴 이름. 자유 운동이면 null이다
     * @property completedSets 완료한 세트 수
     * @property plannedSets 건너뛴 세트를 뺀 전체 세트 수
     */
    data class InProgress(
        val name: String?,
        val completedSets: Int,
        val plannedSets: Int,
    ) : TodayWorkout

    /**
     * 한국 날짜로 오늘 아직 하지 않은 일정이 있다. 여럿이면 첫 일정이다.
     *
     * @property routineName 루틴 이름. 이 폰에 루틴 사본이 없으면 null이다
     */
    data class Planned(
        val routineName: String?,
    ) : TodayWorkout

    /**
     * 오늘 일정을 모두 마쳤다.
     *
     * @property routineName 오늘 첫 일정의 루틴 이름. 사본이 없으면 null이다
     */
    data class Done(
        val routineName: String?,
    ) : TodayWorkout

    /** 진행 중 운동도 오늘 일정도 없다 */
    data object None : TodayWorkout
}
