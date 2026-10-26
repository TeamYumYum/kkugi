package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

// 플랜 T8~T10. H2(MySQL 호환)에서 조회·유일 제약·공통 컬럼을 확인한다. MySQL 적용은 compose 대체 검증으로 본다.
@SpringBootTest
@Transactional
class WeightRecordRepositoryTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 16);
    // 다른 테스트에서 실제로 온보딩한 회원(작은 ID)은 오늘 시작 체중 기록이 있으므로 겹치지 않는 ID를 쓴다(S15P31E101-230)
    private static final long MEMBER = 900_011L;
    private static final long OTHER = 900_012L;

    @Autowired private WeightRecordRepository repository;
    @Autowired private EntityManager entityManager;

    private static WeightRecord record(long memberId, LocalDate day, String kg) {
        return WeightRecord.record(memberId, day, WeightKg.of(new BigDecimal(kg)), DAY);
    }

    @Test
    void findsByMemberAndDate() {
        WeightRecord saved = repository.saveAndFlush(record(1L, DAY, "65.5"));

        assertThat(repository.findByMemberIdAndRecordedOn(1L, DAY))
                .get()
                .extracting(WeightRecord::getId)
                .isEqualTo(saved.getId());
        assertThat(repository.findByMemberIdAndRecordedOn(1L, DAY.minusDays(1))).isEmpty();
        assertThat(repository.findByMemberIdAndRecordedOn(2L, DAY)).isEmpty();
    }

    // S15P31E101-230 플랜 T2. 현재 몸무게는 저장 순서가 아니라 기록 날짜가 가장 늦은 기록이다
    @Test
    void latestIsMostRecentRecordedDate() {
        repository.saveAndFlush(record(MEMBER, DAY, "64.5"));
        repository.saveAndFlush(record(MEMBER, DAY.minusDays(2), "65.0"));
        repository.saveAndFlush(record(OTHER, DAY, "80.0"));

        assertThat(repository.findFirstByMemberIdOrderByRecordedOnDesc(MEMBER))
                .get()
                .satisfies(
                        latest -> {
                            assertThat(latest.getRecordedOn()).isEqualTo(DAY);
                            assertThat(latest.getWeight().getValue()).isEqualByComparingTo("64.5");
                        });
        assertThat(repository.findFirstByMemberIdOrderByRecordedOnDesc(OTHER + 1)).isEmpty();
    }

    @Test
    void rejectsDuplicateDay() {
        repository.saveAndFlush(record(1L, DAY, "65.5"));

        assertThatThrownBy(() -> repository.saveAndFlush(record(1L, DAY, "66.0")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void changeWeightUpdatesStoredValue() {
        WeightRecord saved = repository.saveAndFlush(record(1L, DAY, "65.0"));
        entityManager.clear();

        WeightRecord loaded = repository.findByMemberIdAndRecordedOn(1L, DAY).orElseThrow();
        loaded.changeWeight(WeightKg.of(new BigDecimal("65.8")));
        repository.flush();
        entityManager.clear();

        WeightRecord reloaded = repository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getWeight().getValue()).isEqualByComparingTo("65.80");
        assertThat(reloaded.getRecordedOn()).isEqualTo(DAY);
        assertThat(reloaded.getUpdatedAt()).isAfterOrEqualTo(reloaded.getCreatedAt());
    }

    @Test
    void fillsAuditColumnsAndKeepsScale() {
        WeightRecord saved = repository.saveAndFlush(record(1L, DAY, "65.5"));
        entityManager.clear();

        WeightRecord loaded = repository.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.getUpdatedAt()).isNotNull();
        assertThat(loaded.getWeight().getValue()).isEqualByComparingTo("65.50");
    }
}
