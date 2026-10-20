package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeightRecord;

/**
 * 그날 체중 기록의 결과.
 *
 * @param record 저장된 기록
 * @param created 새로 만들었으면 true, 있던 기록의 체중을 바꿨으면 false
 */
public record WeightRecordResult(WeightRecord record, boolean created) {}
