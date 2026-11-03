package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class LastMealRecommendationRepositoryTest {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 3);
    private static final LocalDateTime NOW = DAY.atTime(17, 10);
    @Autowired private LastMealRecommendationRepository repository;
    @Autowired private EntityManager entityManager;

    private LastMealBasis basis() {
        return new LastMealBasis(
                new BigDecimal("2000"),
                new MacroRatio(new BigDecimal("40"), new BigDecimal("30"), new BigDecimal("30")),
                1600,
                new BigDecimal("185"),
                new BigDecimal("100"),
                new BigDecimal("45"));
    }

    private LastMealRecommendation pending(long memberId, LocalDateTime next) {
        return LastMealRecommendation.firstAttemptFailed(memberId, DAY, basis(), next);
    }

    @Test
    void uniqueMemberDate() {
        LastMealItem item =
                new LastMealItem(
                        1L,
                        "닭가슴살",
                        150,
                        new BigDecimal("165"),
                        BigDecimal.ZERO,
                        new BigDecimal("31"),
                        new BigDecimal("3.6"),
                        "단백질을 채워요");
        LastMealRecommendation saved =
                repository.saveAndFlush(
                        LastMealRecommendation.recommended(974001L, DAY, basis(), item));
        entityManager.clear();
        LastMealRecommendation loaded =
                repository.findByMemberIdAndRecommendationDate(974001L, DAY).orElseThrow();
        assertThat(loaded.getId()).isEqualTo(saved.getId());
        assertThat(loaded.getBasis())
                .usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(basis());
        assertThat(loaded.getItem())
                .usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(item);
        assertThat(loaded.getItem().kcal()).isEqualTo(248);
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.getUpdatedAt()).isNotNull();
        assertThat(repository.existsByMemberIdAndRecommendationDate(974001L, DAY)).isTrue();
        assertThat(repository.existsByMemberIdAndRecommendationDate(974001L, DAY.plusDays(1)))
                .isFalse();
        assertThatThrownBy(() -> repository.saveAndFlush(pending(974001L, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void dueRetries() {
        LastMealRecommendation past =
                repository.saveAndFlush(pending(974011L, NOW.minusSeconds(1)));
        LastMealRecommendation exact = repository.saveAndFlush(pending(974012L, NOW));
        LastMealRecommendation future =
                repository.saveAndFlush(pending(974013L, NOW.plusSeconds(1)));
        LastMealRecommendation stopped = pending(974014L, NOW.minusMinutes(1));
        stopped.abandon(NOW);
        repository.saveAndFlush(stopped);
        entityManager.clear();
        assertThat(repository.findDueRetries(NOW))
                .extracting(LastMealRecommendation::getId)
                .contains(past.getId(), exact.getId())
                .doesNotContain(future.getId(), stopped.getId());
        LastMealRecommendation loaded = repository.findById(past.getId()).orElseThrow();
        assertThat(loaded.getItem()).isNull();
        assertThat(loaded.getNextAttemptAt()).isEqualTo(NOW.minusSeconds(1));
        assertThat(loaded.getBasis().getMacroRatio())
                .usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(basis().getMacroRatio());
    }
}
