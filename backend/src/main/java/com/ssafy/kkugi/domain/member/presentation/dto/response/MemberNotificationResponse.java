package com.ssafy.kkugi.domain.member.presentation.dto.response;

import com.ssafy.kkugi.domain.member.model.MemberNotification;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Map;

/** 알림함의 알림 한 건(S15P31E101-603 D9). */
public record MemberNotificationResponse(
        @Schema(
                        description = "알림 ID. 읽음 처리에 쓴다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "12")
                Long id,
        @Schema(
                        description =
                                "알림 종류. 지금은 LAST_MEAL(마지막 끼니 추천), WEEKLY_REPORT(주간 리포트 도착)이고 늘어날 수 있다."
                                        + " 모르는 값은 화면 이동 없이 보여 준다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "WEEKLY_REPORT")
                String type,
        @Schema(
                        description = "알림 제목. 푸시와 같다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "지난주 리포트가 도착했어요")
                String title,
        @Schema(
                        description = "알림 본문. 푸시와 같다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "지난주 식단과 운동을 한눈에 확인해 보세요.")
                String body,
        @Schema(
                        description =
                                "화면을 열 때 쓰는 추가 데이터. 푸시 데이터 메시지의 추가 필드와 같다."
                                        + " LAST_MEAL은 date, WEEKLY_REPORT는 weekStartDate(yyyy-MM-dd)를 싣는다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "{\"weekStartDate\":\"2026-11-02\"}")
                Map<String, String> data,
        @Schema(
                        description = "보낸 시각. 같은 알림을 다시 보내면 바뀐다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-11-09T09:00:00+09:00")
                OffsetDateTime sentAt,
        @Schema(
                        description = "읽었는가",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "false")
                boolean read) {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public static MemberNotificationResponse from(MemberNotification notification) {
        return new MemberNotificationResponse(
                notification.getId(),
                notification.getType(),
                notification.getTitle(),
                notification.getBody(),
                notification.getData(),
                notification.getSentAt().atZone(SEOUL).toOffsetDateTime(),
                notification.isRead());
    }
}
