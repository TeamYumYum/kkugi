package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.growth.application.GrowthToday;
import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgmentRepository;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-154 T1~T5. 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 핸들러가 실제로 돈다(ADR-0008 AFTER_COMMIT).
// 오늘은 10/21로 고정한다. 날짜는 2026년 한국 시간 기준이다.
@org.springframework.test.context.jdbc.Sql("/growth/badge-definitions.sql")
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class MemberOnboardedHandlerTest {
    @org.springframework.beans.factory.annotation.Autowired
    protected MemberBadgeRepository memberBadgeRepository;

    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private GrowthRecordRepository growthRecordRepository;
    @Autowired private DailyJudgmentRepository dailyJudgmentRepository;
    @Autowired private WeeklyJudgmentRepository weeklyJudgmentRepository;
    @Autowired private MeterRegistry meterRegistry;
    @MockitoSpyBean private GrowthService growthService;
    @MockitoBean private GrowthToday today;

    private static LocalDate d(int month, int day) {
        return LocalDate.of(2026, month, day);
    }

    @BeforeEach
    @AfterEach
    void cleanGrowthTables() {
        memberBadgeRepository.deleteAllInBatch();
        dailyJudgmentRepository.deleteAllInBatch();
        weeklyJudgmentRepository.deleteAllInBatch();
        growthRecordRepository.deleteAllInBatch();
    }

    @BeforeEach
    void fixToday() {
        given(today.get()).willReturn(d(10, 21));
    }

    /** 트랜잭션 안에서 온보딩 완료 사실을 발행하고 커밋한다. Member의 온보딩 유스케이스와 같은 순서다. */
    private void publishAndCommit(long memberId) {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> eventPublisher.publishEvent(new MemberOnboarded(memberId)));
        EventExecutorIdle.waitFor(eventExecutor);
    }

    @Test
    void 온보딩이_커밋되면_꾸기가_시작된다() {
        publishAndCommit(1L);

        GrowthRecord record = growthRecordRepository.findByMemberId(1L).orElseThrow();
        assertThat(record.getStartedOn()).isEqualTo(d(10, 21));
        assertThat(record.getDietStreak().getCurrent()).isZero();
        assertThat(record.getWorkoutStreak().getCurrent()).isZero();
    }

    @Test
    void 온보딩이_롤백되면_시작하지_않는다() {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            eventPublisher.publishEvent(new MemberOnboarded(1L));
                            status.setRollbackOnly();
                        });
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(growthRecordRepository.findByMemberId(1L)).isEmpty();
    }

    @Test
    void 커밋_직전에_실패해_롤백되면_시작하지_않는다() {
        // 리뷰 C3. 발행 뒤 커밋 직전 단계에서 실패하면 온보딩은 롤백된다. 커밋이 끝난 뒤에만 받아야 꾸기가 시작되지 않는다.
        // 커밋 전 단계(BEFORE_COMMIT)에서 받는 구현은 성장 기록을 따로 커밋하므로 이 테스트에서 실패한다
        assertThatThrownBy(
                        () ->
                                new TransactionTemplate(transactionManager)
                                        .executeWithoutResult(
                                                status -> {
                                                    eventPublisher.publishEvent(
                                                            new MemberOnboarded(1L));
                                                    TransactionSynchronizationManager
                                                            .registerSynchronization(
                                                                    new TransactionSynchronization() {
                                                                        @Override
                                                                        public void beforeCommit(
                                                                                boolean readOnly) {
                                                                            throw new IllegalStateException(
                                                                                    "커밋 직전 실패");
                                                                        }
                                                                    });
                                                }))
                .isInstanceOf(IllegalStateException.class);
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(growthRecordRepository.findByMemberId(1L)).isEmpty();
    }

    @Test
    void 같은_이벤트가_두_번_와도_하나만_남는다() {
        publishAndCommit(1L);
        given(today.get()).willReturn(d(10, 22));

        assertThatCode(() -> publishAndCommit(1L)).doesNotThrowAnyException();

        assertThat(growthRecordRepository.count()).isEqualTo(1);
        assertThat(growthRecordRepository.findByMemberId(1L).orElseThrow().getStartedOn())
                .isEqualTo(d(10, 21));
    }

    @Test
    void 먼저_보관된_판정으로_스트릭을_센다() {
        growthService.applyDailyResult(2L, d(10, 20), true);

        publishAndCommit(2L);

        assertThat(
                        growthRecordRepository
                                .findByMemberId(2L)
                                .orElseThrow()
                                .getDietStreak()
                                .getCurrent())
                .isEqualTo(1);
    }

    @Test
    void 시작이_실패해도_온보딩_커밋은_그대로다(CapturedOutput output) {
        doThrow(new IllegalStateException("시작 실패"))
                .when(growthService)
                .start(anyLong(), any(LocalDate.class));

        assertThatCode(() -> publishAndCommit(1L)).doesNotThrowAnyException();

        assertThat(growthRecordRepository.findByMemberId(1L)).isEmpty();
        assertThat(output).contains("온보딩 뒤 성장 시작에 실패했다").contains("memberId=1");
    }

    // S15P31E101-156 T5. 잠금 대기 초과·교착은 다시 시도해 성장 기록을 만든다
    @Test
    void 잠금_실패는_다시_시도해_성공한다(CapturedOutput output) {
        doThrow(new PessimisticLockingFailureException("잠금 대기 초과"))
                .doCallRealMethod()
                .when(growthService)
                .start(anyLong(), any(LocalDate.class));

        publishAndCommit(1L);

        assertThat(growthRecordRepository.findByMemberId(1L)).isPresent();
        verify(growthService, times(2)).start(1L, d(10, 21));
        assertThat(output).doesNotContain("온보딩 뒤 성장 시작에 실패했다");
    }

    // S15P31E101-156 T6. 낙관적 충돌은 Growth 안에서 이미 다시 시도하므로 바깥에서 또 하지 않는다
    @Test
    void 낙관적_충돌은_바깥에서_다시_하지_않는다(CapturedOutput output) {
        doThrow(new OptimisticLockingFailureException("버전 충돌"))
                .when(growthService)
                .start(anyLong(), any(LocalDate.class));

        assertThatCode(() -> publishAndCommit(1L)).doesNotThrowAnyException();

        verify(growthService, times(1)).start(1L, d(10, 21));
        assertThat(output).contains("온보딩 뒤 성장 시작에 실패했다").contains("memberId=1");
    }

    // S15P31E101-156 T7. 재시도를 모두 실패하면 오류 로그와 최종 실패 지표를 남기고 던지지 않는다
    @Test
    void 재시도를_모두_실패하면_로그와_지표를_남긴다(CapturedOutput output) {
        doThrow(new PessimisticLockingFailureException("잠금 대기 초과"))
                .when(growthService)
                .start(anyLong(), any(LocalDate.class));
        double before = exhausted();

        assertThatCode(() -> publishAndCommit(1L)).doesNotThrowAnyException();

        verify(growthService, times(4)).start(1L, d(10, 21));
        assertThat(output).contains("온보딩 뒤 성장 시작에 실패했다").contains("memberId=1");
        assertThat(exhausted()).isEqualTo(before + 1);
    }

    private double exhausted() {
        Counter counter =
                meterRegistry
                        .find("kkugi.event.retry.exhausted")
                        .tag("handler", "MemberOnboardedHandler")
                        .counter();
        return counter == null ? 0 : counter.count();
    }
}
