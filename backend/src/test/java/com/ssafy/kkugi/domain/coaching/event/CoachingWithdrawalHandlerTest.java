package com.ssafy.kkugi.domain.coaching.event;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

import com.ssafy.kkugi.domain.coaching.application.CoachingMemberEraser;
import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import org.junit.jupiter.api.Test;

// S15P31E101-285 플랜 T7. 탈퇴는 이미 커밋되었으므로 Coaching 삭제가 실패해도 예외를 밖으로 내지 않는다.
class CoachingWithdrawalHandlerTest {

    private final CoachingMemberEraser eraser = mock(CoachingMemberEraser.class);
    private final CoachingWithdrawalHandler handler = new CoachingWithdrawalHandler(eraser);

    @Test
    void 삭제가_실패해도_예외를_던지지_않는다() {
        willThrow(new IllegalStateException("db down")).given(eraser).erase(1L);

        assertThatCode(() -> handler.on(new MemberWithdrawn(1L))).doesNotThrowAnyException();
    }
}
