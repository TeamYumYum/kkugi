package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgmentRepository;
import java.time.LocalDate;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Growth 유스케이스를 실제 DB(H2)와 실제 커밋·롤백으로 확인하는 테스트의 공통 준비. 테스트 메서드를 트랜잭션으로 감싸지 않는다. 동시 도착과 저장 실패는 저장소
 * 대역(spy)으로 일으키고, 대역은 기본으로 실제 저장소에 위임한다. MySQL REPEATABLE READ에서의 동작은 compose MySQL 대체 검증으로 본다.
 */
@SpringBootTest
abstract class GrowthIntegrationTestSupport {

    @Autowired protected GrowthService service;
    @MockitoSpyBean protected GrowthRecordRepository growthRecordRepository;
    @MockitoSpyBean protected DailyJudgmentRepository dailyJudgmentRepository;
    @MockitoSpyBean protected WeeklyJudgmentRepository weeklyJudgmentRepository;

    /** 이 테스트들은 커밋하므로 앞뒤로 Growth 테이블을 비운다. 같은 H2 메모리 DB를 쓰는 다른 테스트에 행을 남기지 않기 위해서다. */
    @BeforeEach
    @AfterEach
    void cleanGrowthTables() {
        dailyJudgmentRepository.deleteAllInBatch();
        weeklyJudgmentRepository.deleteAllInBatch();
        growthRecordRepository.deleteAllInBatch();
    }

    protected static LocalDate d(int month, int day) {
        return LocalDate.of(2026, month, day);
    }

    protected GrowthRecord growth(long memberId) {
        return growthRecordRepository.findByMemberId(memberId).orElseThrow();
    }

    /** 성장을 시작하고 하루 판정 결과를 차례로 반영해 전제를 만든다. 날짜는 10월이다. */
    protected void startWithDiet(long memberId, int... achievedOctoberDays) {
        service.start(memberId, d(9, 28));
        for (int day : achievedOctoberDays) {
            service.applyDailyResult(memberId, d(10, day), true);
        }
    }

    protected int dietDays(long memberId) {
        return growth(memberId).getDietStreak().getCurrent();
    }

    protected int dietLongest(long memberId) {
        return growth(memberId).getDietStreak().getLongest();
    }

    /** 대역의 기본 동작(실제 저장소 호출)을 그대로 수행한다. JDK 프록시인 저장소도 위임으로 감싸져 있어 이 방법으로 부른다. */
    protected static Object callReal(Object spy, InvocationOnMock invocation) throws Throwable {
        return Mockito.mockingDetails(spy)
                .getMockCreationSettings()
                .getDefaultAnswer()
                .answer(invocation);
    }

    /**
     * 두 반영을 엇갈리게 실행한다. 두 쪽이 모두 {@code install}로 건 지점을 지난 뒤에 {@code first}가 끝까지 커밋하고, 그다음 {@code
     * second}가 이어서 커밋한다. 지점에서는 각 스레드의 첫 호출만 멈추므로 재시도는 그대로 지나간다.
     *
     * @param install 대역 메서드에 넘겨받은 Answer를 거는 코드. Answer는 실제 호출을 먼저 수행한다
     */
    protected void interleave(Runnable first, Runnable second, Consumer<Answer<Object>> install)
            throws Exception {
        CyclicBarrier bothReached = new CyclicBarrier(2);
        CountDownLatch firstDone = new CountDownLatch(1);
        Set<Thread> paused = ConcurrentHashMap.newKeySet();
        AtomicReference<Thread> secondThread = new AtomicReference<>();
        install.accept(
                invocation -> {
                    Object result = callReal(invocation.getMock(), invocation);
                    Thread current = Thread.currentThread();
                    if (paused.add(current)) {
                        bothReached.await(10, TimeUnit.SECONDS);
                        if (current == secondThread.get()) {
                            firstDone.await(10, TimeUnit.SECONDS);
                        }
                    }
                    return result;
                });
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch secondKnown = new CountDownLatch(1);
            Future<?> b =
                    pool.submit(
                            () -> {
                                secondThread.set(Thread.currentThread());
                                secondKnown.countDown();
                                second.run();
                            });
            secondKnown.await(10, TimeUnit.SECONDS);
            Future<?> a =
                    pool.submit(
                            () -> {
                                try {
                                    first.run();
                                } finally {
                                    firstDone.countDown();
                                }
                            });
            a.get(30, TimeUnit.SECONDS);
            b.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            Mockito.reset(
                    growthRecordRepository, dailyJudgmentRepository, weeklyJudgmentRepository);
        }
        assertThat(paused).as("두 반영이 모두 엇갈리는 지점을 지났다").hasSize(2);
    }
}
