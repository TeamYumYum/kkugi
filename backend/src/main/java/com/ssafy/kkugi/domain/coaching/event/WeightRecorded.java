package com.ssafy.kkugi.domain.coaching.event;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 그날 체중을 기록했다(REQ-COACH-10, ADR-0008). 새로 만들 때와 같은 날 다시 기록해 바꿀 때 모두 발행하고, 저장 트랜잭션이 커밋된 뒤에만 구독자에게
 * 전달된다. Member는 이 사실로 프로필 몸무게를 맞춘다(S15P31E101-230). 다른 도메인이 받으므로 Coaching의 model 타입을 싣지 않는다.
 *
 * @param recordedOn 기록 날짜(한국 시간)
 * @param weightKg 저장한 체중. 소수 둘째 자리
 * @param latest 저장한 기록이 그 회원의 가장 늦은 날짜 기록인가. 저장 트랜잭션 안에서 본 값이라, 같은 회원의 다른 날짜 기록이 동시에 들어오면 둘 다 참일 수
 *     있다. 같은 날 기록이 겹칠 때도 둘 다 참이라 구독자의 처리 순서에 따라 앞의 값이 남을 수 있다(플랜 S15P31E101-230 D5)
 */
public record WeightRecorded(
        Long memberId, LocalDate recordedOn, BigDecimal weightKg, boolean latest) {}
