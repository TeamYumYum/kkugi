package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 기간 안의 체중 기록. 날짜 오름차순이고 기록이 없는 날은 빠진다. */
public record WeightRecordListResponse(
        @Schema(description = "날짜 오름차순", requiredMode = Schema.RequiredMode.REQUIRED)
                List<WeightRecordResponse> items) {

    public static WeightRecordListResponse from(List<WeightRecord> records) {
        return new WeightRecordListResponse(
                records.stream().map(WeightRecordResponse::from).toList());
    }
}
