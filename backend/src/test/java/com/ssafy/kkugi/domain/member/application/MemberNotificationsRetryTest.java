package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

// S15P31E101-603 플랜 T4. 같은 키의 동시 저장으로 유일 제약에 걸리면 한 번 다시 저장한다. 다시 저장하면 먼저 만든 행을 덮어쓴다.
class MemberNotificationsRetryTest {

    private static final Map<String, String> DATA = Map.of("date", "2026-11-10");

    private final MemberNotificationWriter writer = mock(MemberNotificationWriter.class);
    private final MemberNotifications memberNotifications = new MemberNotifications(writer, null);

    @Test
    void 유일_제약에_걸리면_한_번_다시_저장한다() {
        given(writer.upsert(7L, "LAST_MEAL:2026-11-10", "제목", "본문", DATA))
                .willThrow(new DataIntegrityViolationException("uk"))
                .willReturn(true);

        assertThatCode(
                        () ->
                                memberNotifications.record(
                                        7L, "LAST_MEAL:2026-11-10", "제목", "본문", DATA))
                .doesNotThrowAnyException();

        verify(writer, times(2)).upsert(7L, "LAST_MEAL:2026-11-10", "제목", "본문", DATA);
    }
}
