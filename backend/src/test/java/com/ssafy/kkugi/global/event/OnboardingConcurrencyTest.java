package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberRegistrar;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// 플랜 S15P31E101-156 T1. 커밋 뒤 핸들러가 요청의 연결을 쥔 채 두 번째 연결을 기다리면, 연결 풀(기본 10개)보다 많은 동시 온보딩에서 핸들러가 연결을
// 얻지 못하고 실패한다. 실제 온보딩 유스케이스를 동시에 불러 세 핸들러의 결과(성장 기록, 코칭 계획, 첫 체중 기록)가 모두 남는지 본다.
// 연결 대기는 기본 30초 대신 3초로 줄인다. 교착은 대기 시간과 무관하게 생기고, 30초면 빌드가 지나치게 느려지기 때문이다.
// 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 핸들러가 실제로 돈다. 남긴 행은 지워 다른 테스트에 섞이지 않게 한다.
@SpringBootTest(properties = "spring.datasource.hikari.connection-timeout=3000")
class OnboardingConcurrencyTest {

    private static final int CONCURRENT = 20;

    @Autowired private MemberRegistrar memberRegistrar;
    @Autowired private MemberOnboardingService memberOnboardingService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;

    private final List<Long> memberIds = new ArrayList<>();

    @AfterEach
    void removeRows() {
        for (Long memberId : memberIds) {
            GrowthStartPublications.deleteAfterIdle(jdbc, eventExecutor, memberId);
            jdbc.update("delete from weight_record where member_id = ?", memberId);
            jdbc.update("delete from program where member_id = ?", memberId);
            jdbc.update("delete from growth_record where member_id = ?", memberId);
            jdbc.update("delete from growth_member_lock where member_id = ?", memberId);
        }
    }

    @Test
    void 풀보다_많은_동시_온보딩도_후속_처리가_모두_끝난다() throws Exception {
        for (int i = 0; i < CONCURRENT; i++) {
            String providerUserId = "onboarding-concurrency-" + UUID.randomUUID();
            memberIds.add(
                    memberRegistrar
                            .register(
                                    new SocialIdentity(
                                            SocialProvider.EMAIL_DEV,
                                            providerUserId,
                                            providerUserId))
                            .getId());
        }

        CyclicBarrier start = new CyclicBarrier(CONCURRENT);
        List<Future<?>> calls = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(CONCURRENT)) {
            for (Long memberId : memberIds) {
                calls.add(
                        pool.submit(
                                () -> {
                                    start.await(10, TimeUnit.SECONDS);
                                    memberOnboardingService.completeOnboarding(memberId, profile());
                                    return null;
                                }));
            }
            for (Future<?> call : calls) {
                call.get(60, TimeUnit.SECONDS);
            }
        }

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(
                        () -> {
                            assertThat(countOf("growth_record")).isEqualTo(CONCURRENT);
                            assertThat(countOf("program")).isEqualTo(CONCURRENT);
                            assertThat(countOf("weight_record")).isEqualTo(CONCURRENT);
                        });
    }

    private int countOf(String table) {
        String in = String.join(",", memberIds.stream().map(String::valueOf).toList());
        return jdbc.queryForObject(
                "select count(distinct member_id) from "
                        + table
                        + " where member_id in ("
                        + in
                        + ")",
                Integer.class);
    }

    private static ProfileCommand profile() {
        return new ProfileCommand(
                "꾸기친구",
                HealthGoal.MAINTAIN,
                Gender.MALE,
                LocalDate.of(1998, 3, 2),
                new BigDecimal("175.0"),
                new BigDecimal("70.0"),
                ActivityLevel.LIGHT);
    }
}
