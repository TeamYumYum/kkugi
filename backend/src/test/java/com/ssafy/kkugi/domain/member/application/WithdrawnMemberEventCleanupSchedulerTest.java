package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.global.event.MemberEventPublications;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

class WithdrawnMemberEventCleanupSchedulerTest {

    private final WithdrawnMembers withdrawnMembers = mock(WithdrawnMembers.class);
    private final MemberEventPublications publications = mock(MemberEventPublications.class);
    private final WithdrawnMemberEventCleanupScheduler scheduler =
            new WithdrawnMemberEventCleanupScheduler(withdrawnMembers, publications);

    @Test
    void 한국시간_4시와_서버_시작_때_서로_다른_잠금으로_돈다() throws Exception {
        var daily = WithdrawnMemberEventCleanupScheduler.class.getMethod("daily");
        var startup = WithdrawnMemberEventCleanupScheduler.class.getMethod("onStartup");

        assertThat(daily.getAnnotation(Scheduled.class).cron()).isEqualTo("0 0 4 * * *");
        assertThat(daily.getAnnotation(Scheduled.class).zone()).isEqualTo("Asia/Seoul");
        assertThat(startup.getAnnotation(EventListener.class).value())
                .containsExactly(ApplicationReadyEvent.class);
        assertThat(daily.getAnnotation(SchedulerLock.class).name())
                .isNotEqualTo(startup.getAnnotation(SchedulerLock.class).name());
    }

    @Test
    void 최근에_탈퇴한_회원의_발행_기록을_지운다() {
        given(withdrawnMembers.idsInCleanupWindow()).willReturn(List.of(1L, 2L));

        scheduler.daily();
        scheduler.onStartup();

        verify(publications, times(2)).erase(List.of(1L, 2L));
    }

    @Test
    void 실패해도_던지지_않는다() {
        given(withdrawnMembers.idsInCleanupWindow())
                .willThrow(new IllegalStateException("db down"));

        assertThatCode(scheduler::onStartup).doesNotThrowAnyException();
        assertThatCode(scheduler::daily).doesNotThrowAnyException();
        verify(publications, never()).erase(any());
    }
}
