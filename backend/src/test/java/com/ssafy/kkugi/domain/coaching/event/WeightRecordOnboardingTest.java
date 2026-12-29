package com.ssafy.kkugi.domain.coaching.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.coaching.application.StartWeightService;
import com.ssafy.kkugi.domain.coaching.application.WeightRecordResult;
import com.ssafy.kkugi.domain.coaching.application.WeightRecordService;
import com.ssafy.kkugi.domain.coaching.application.WeightRecordWriter;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import com.ssafy.kkugi.domain.coaching.model.WeightSource;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberRegistrar;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.GrowthStartPublications;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// S15P31E101-230 플랜 T5~T7, T16·T17. Member의 실제 온보딩 유스케이스가 커밋한 뒤 Coaching이 시작 체중을 첫 체중 기록으로 남기는지 끝에서
// 끝까지
// 확인한다.
// 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 핸들러가 돈다. 남긴 기록과 계획은 지워 다른 테스트에 섞이지 않게 한다.
@SpringBootTest
class WeightRecordOnboardingTest {

    @Autowired private MemberRegistrar memberRegistrar;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private MemberOnboardingService memberOnboardingService;
    @Autowired private WeightRecordOnboardingHandler handler;
    @Autowired private StartWeightService startWeightService;
    @Autowired private WeightRecordService weightRecordService;
    @Autowired private WeightRecordWriter weightRecordWriter;
    @Autowired private WeightRecordRepository weightRecords;
    @Autowired private CoachingPlanRepository planRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private Long memberId;
    private LocalDate today;

    @BeforeEach
    void onboard() {
        String providerUserId = "weight-onboarding-" + UUID.randomUUID();
        memberId =
                memberRegistrar
                        .register(
                                new SocialIdentity(
                                        SocialProvider.EMAIL_DEV, providerUserId, providerUserId))
                        .getId();
        memberOnboardingService.completeOnboarding(
                memberId,
                new ProfileCommand(
                        "꾸기친구",
                        HealthGoal.LOSE,
                        Gender.FEMALE,
                        LocalDate.of(1996, 3, 1),
                        new BigDecimal("160.0"),
                        new BigDecimal("70.0"),
                        ActivityLevel.MODERATE));
        today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        EventExecutorIdle.waitFor(eventExecutor);
    }

    @AfterEach
    void removeRecordsAndPlan() {
        GrowthStartPublications.deleteAfterIdle(jdbcTemplate, eventExecutor, memberId);
        jdbcTemplate.update("delete from weight_record where member_id = ?", memberId);
        planRepository.findByMemberIdAndEndedOnIsNull(memberId).ifPresent(planRepository::delete);
    }

    @Test
    void recordsStartWeightTodayAfterOnboarding() {
        List<WeightRecord> records = recordsOfMember();

        assertThat(records).hasSize(1);
        WeightRecord start = records.getFirst();
        assertThat(start.getRecordedOn()).isEqualTo(today);
        assertThat(start.getWeight().getValue()).isEqualByComparingTo("70.00");
        assertThat(start.getSource()).isEqualTo(WeightSource.ONBOARDING);
    }

    @Test
    void duplicateEventKeepsOneRecord() {
        Long firstId = recordsOfMember().getFirst().getId();

        handler.on(new MemberOnboarded(memberId, today));
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(recordsOfMember()).extracting(WeightRecord::getId).containsExactly(firstId);
        // T17. 그날 기록이 있으면 쓰기 전에 건너뛴다. 쓰기 부품을 직접 불러, 유일 키 위반 예외로 막히는 것이 아님을 확인한다
        assertThat(
                        weightRecordWriter.recordStartIfAbsent(
                                memberId, WeightKg.of(new BigDecimal("70.0")), today))
                .isFalse();
        assertThat(startWeightService.recordStartWeight(memberId, today)).isFalse();
    }

    // ADR-0039 T3. 다음 날 다시 전달되어도 시작 체중은 온보딩한 날의 한 건이다
    @Test
    void redeliveryOnLaterDayKeepsOnboardingDateRecord() {
        jdbcTemplate.update("delete from weight_record where member_id = ?", memberId);
        LocalDate onboardedOn = today.minusDays(1);

        handler.on(new MemberOnboarded(memberId, onboardedOn));
        handler.on(new MemberOnboarded(memberId, onboardedOn));

        assertThat(recordsOfMember())
                .singleElement()
                .extracting(WeightRecord::getRecordedOn)
                .isEqualTo(onboardedOn);
    }

    @Test
    void keepsMemberRecordOfTheSameDay() {
        jdbcTemplate.update("delete from weight_record where member_id = ?", memberId);
        weightRecords.saveAndFlush(
                WeightRecord.record(memberId, today, WeightKg.of(new BigDecimal("65.0")), today));

        handler.on(new MemberOnboarded(memberId, today));
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(startWeightService.recordStartWeight(memberId, today)).isFalse();
        assertThat(recordsOfMember())
                .singleElement()
                .satisfies(
                        record -> {
                            assertThat(record.getWeight().getValue()).isEqualByComparingTo("65.00");
                            assertThat(record.getSource()).isEqualTo(WeightSource.MANUAL);
                        });
    }

    // T16. 온보딩 당일 회원이 체중을 기록하면 그날 기록의 값과 출처가 회원 것이 된다
    @Test
    void memberRecordOnOnboardingDayBecomesManual() {
        WeightRecordResult result =
                weightRecordService.record(memberId, today, new BigDecimal("69.5"));

        assertThat(result.created()).isFalse();
        assertThat(recordsOfMember())
                .singleElement()
                .satisfies(
                        record -> {
                            assertThat(record.getWeight().getValue()).isEqualByComparingTo("69.50");
                            assertThat(record.getSource()).isEqualTo(WeightSource.MANUAL);
                        });
    }

    private List<WeightRecord> recordsOfMember() {
        return weightRecords.findByMemberIdAndRecordedOnBetweenOrderByRecordedOnAsc(
                memberId, WeightRecord.EARLIEST_DATE, today);
    }
}
