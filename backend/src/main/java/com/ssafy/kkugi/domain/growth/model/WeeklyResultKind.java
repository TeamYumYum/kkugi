package com.ssafy.kkugi.domain.growth.model;

/**
 * 주간 판정 기록의 결과 종류(모델 문서 2.2, ERD 6장 {@code growth_weekly_judgment.result_kind}, 플랜 S15P31E101-225
 * 설계 5).
 *
 * <p>Growth가 같은 주의 결과를 두 번 받았을 때 "같은 결과가 또 온 것"과 "운영이 확인해 바로잡은 것"을 구분하려고 둔다. 이 구분이 없으면 둘 다 중복으로 보여
 * 문의 복구(Q-GROWTH-13 운동 항목, W15)를 반영할 수 없다.
 *
 * <p>저장은 문자열이다. MySQL {@code ENUM} 타입과 {@code ORDINAL}을 쓰지 않으므로 값의 선언 순서를 바꿔도 저장된 데이터의 뜻이 달라지지
 * 않는다(스키마 규칙 1장·2장·6장).
 */
public enum WeeklyResultKind {

    /** Coaching이 보낸 일반 판정 결과. 같은 주의 첫 결과만 인정하고 뒤의 일반 결과는 무시한다(규칙 7). */
    INITIAL,

    /** 운영이 확인해 바로잡은 복구 결과(W15). 미달성에서 달성 방향으로만 바꾸며, 복구된 주는 뒤늦게 도착한 일반 미달성 결과가 덮지 못한다(W17, 설계 6). */
    RECOVERY
}
