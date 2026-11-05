package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import java.time.LocalDateTime;

/**
 * 주간 재조정의 스냅숏(구현 기준 4.1). 읽은 시점의 사실이고 바뀌지 않는다. 쓰기 단계는 {@code planId}와 {@code planUpdatedAt}으로 그 사이
 * 계획이 바뀌었는지 본다.
 *
 * @param planId 읽을 때 열려 있던 계획 버전
 * @param planUpdatedAt 그 버전 행이 마지막으로 바뀐 시각. 프로필 변경(재계산 대기)처럼 같은 행만 바뀐 경우를 잡는다
 * @param input 이번 계산에 쓴 현재 프로필과 최신 체중
 * @param request 계산 서버에 보낼 요청
 */
public record AdjustmentSnapshot(
        long memberId,
        long planId,
        LocalDateTime planUpdatedAt,
        PlanInput input,
        PlanAdjuster.Request request) {}
