package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.member.application.WithdrawnMembers;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

// 플랜 S15P31E101-290 T16~T18. 매일 04:00(한국 시간)과 서버 시작 때 돌고, 한 회원의 실패나 대상 조회 실패가 작업 밖으로 나가지 않는다.
@ExtendWith(OutputCaptureExtension.class)
class CoachingWithdrawalCleanupSchedulerTest {

    private final WithdrawnMembers withdrawnMembers = mock(WithdrawnMembers.class);
    private final CoachingMemberEraser eraser = mock(CoachingMemberEraser.class);
    private final CoachingWithdrawalCleanupScheduler scheduler =
            new CoachingWithdrawalCleanupScheduler(withdrawnMembers, eraser);

    // T16
    @Test
    void 한국시간_4시와_서버_시작_때_돈다() throws Exception {
        Scheduled scheduled =
                CoachingWithdrawalCleanupScheduler.class
                        .getMethod("daily")
                        .getAnnotation(Scheduled.class);
        EventListener listener =
                CoachingWithdrawalCleanupScheduler.class
                        .getMethod("onStartup")
                        .getAnnotation(EventListener.class);

        assertThat(scheduled.cron()).isEqualTo("0 0 4 * * *");
        assertThat(scheduled.zone()).isEqualTo("Asia/Seoul");
        assertThat(listener.value()).containsExactly(ApplicationReadyEvent.class);
    }

    // T17
    @Test
    void 한_회원이_실패해도_다음_회원을_처리하고_회원_ID를_로그에_남긴다(CapturedOutput output) {
        given(withdrawnMembers.idsInCleanupWindow()).willReturn(List.of(1L, 2L));
        willThrow(new IllegalStateException("정리 실패")).given(eraser).erase(1L);

        assertThatCode(scheduler::daily).doesNotThrowAnyException();

        verify(eraser).erase(2L);
        assertThat(output)
                .contains("탈퇴 회원의 Coaching 데이터 정리에 실패했다")
                .contains("memberId=1")
                .contains("대상=2, 실패=1");
    }

    // T18
    @Test
    void 대상_조회가_실패해도_던지지_않는다(CapturedOutput output) {
        given(withdrawnMembers.idsInCleanupWindow())
                .willThrow(new IllegalStateException("db down"));

        assertThatCode(scheduler::onStartup).doesNotThrowAnyException();
        assertThatCode(scheduler::daily).doesNotThrowAnyException();

        verify(eraser, never()).erase(ArgumentMatchers.anyLong());
        assertThat(output).contains("탈퇴 회원의 Coaching 데이터 정리 작업이 대상을 읽지 못했다");
    }
}
