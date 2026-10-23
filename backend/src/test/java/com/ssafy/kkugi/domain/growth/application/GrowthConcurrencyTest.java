package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;

import com.ssafy.kkugi.domain.growth.model.WeeklyResultKind;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * 플랜 S15P31E101-225 T13·T14·T17. 회원별 잠금 행이 성장 시작과 판정 반영의 경합을 어떻게 막는지 실제 커밋·롤백으로 확인한다(설계 9·10).
 *
 * <p>엇갈리는 자리는 잠금을 잡기 전이다. 잠금을 쥔 채 멈추면 상대가 들어오지 못하는데, 그렇게 막는 것이 이 잠금의 목적이기 때문이다 ({@link
 * GrowthIntegrationTestSupport#pauseBeforeMemberLock}).
 */
class GrowthConcurrencyTest extends GrowthIntegrationTestSupport {

    @Test
    void 잠금_행도_없는_회원의_성장_시작과_주간_결과가_겹쳐도_둘_다_반영된다() throws Exception {
        // T13, W17. 성장 기록이 없는 순간은 기존 낙관적 잠금이 보호하지 못한다. 양쪽 선행 순서를 모두 본다
        interleave(
                () -> service.start(1L, d(9, 28)),
                () -> service.applyWeeklyResult(1L, d(9, 28), true),
                this::pauseBeforeMemberLock);

        assertThat(growthRecordRepository.findByMemberId(1L)).isPresent();
        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(1L))
                .hasSize(1);
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(1);

        interleave(
                () -> service.applyWeeklyResult(2L, d(9, 28), true),
                () -> service.start(2L, d(9, 28)),
                this::pauseBeforeMemberLock);

        assertThat(growthRecordRepository.findByMemberId(2L)).isPresent();
        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(2L))
                .hasSize(1);
        // 뒤에 온 결과를 기다리지 않고 그 자리에서 정확한 값이 나온다
        assertThat(growth(2L).getWorkoutStreak().getCurrent()).isEqualTo(1);
    }

    @Test
    void 서로_다른_주의_결과가_동시에_와도_유실되지_않는다() throws Exception {
        // T14 앞부분
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);

        interleave(
                () -> service.applyWeeklyResult(1L, d(10, 5), true),
                () -> service.applyWeeklyResult(1L, d(10, 12), true),
                this::pauseBeforeMemberLock);

        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(1L))
                .hasSize(3);
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(3);
        assertThat(growth(1L).getWorkoutStreak().getLongest()).isEqualTo(3);
    }

    @Test
    void 같은_주의_복구가_동시에_두_번_와도_한_번_반영된_것과_같다() throws Exception {
        // T14 뒷부분, W15. 복구는 멱등하므로 경합해도 결과가 같다
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), false);
        service.applyWeeklyResult(1L, d(10, 12), true);

        interleave(
                () -> service.recoverWeeklyResult(1L, d(10, 5)),
                () -> service.recoverWeeklyResult(1L, d(10, 5)),
                this::pauseBeforeMemberLock);

        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(1L))
                .filteredOn(j -> j.getWeekStartDate().equals(d(10, 5)))
                .hasSize(1);
        assertThat(
                        weeklyJudgmentRepository
                                .findByMemberIdAndWeekStartDate(1L, d(10, 5))
                                .orElseThrow()
                                .getResultKind())
                .isEqualTo(WeeklyResultKind.RECOVERY);
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(3);
        assertThat(growth(1L).getWorkoutStreak().getLongest()).isEqualTo(3);
    }

    @Test
    void 잠금_행_생성_경합은_오류_없이_지나간다() throws Exception {
        // T17 앞부분. 유일 제약에 걸린 쪽은 새 트랜잭션에서 상대가 만든 행을 확인하고 이어간다(설계 10)
        interleave(
                () -> service.applyWeeklyResult(4L, d(9, 28), true),
                () -> service.applyWeeklyResult(4L, d(10, 5), true),
                this::pauseBeforeMemberLock);

        assertThat(memberLockRepository.existsByMemberId(4L)).isTrue();
        assertThat(memberLockRepository.findAll())
                .filteredOn(l -> l.getMemberId() == 4L)
                .hasSize(1);
        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(4L))
                .hasSize(2);
    }

    @Test
    void 잠금을_잡지_못하면_숨기지_않고_오류를_올린다() {
        // T17 가운데. 대기 시간을 넘겼거나 교착이 난 것은 정상 경합이 아니다. 재시도로 삼키지 않는다(플랜 4장 U3)
        service.start(1L, d(9, 28));
        doThrow(new CannotAcquireLockException("잠금 대기 시간 초과"))
                .when(memberLockRepository)
                .findForUpdateByMemberId(anyLong());

        assertThatThrownBy(() -> service.applyWeeklyResult(1L, d(10, 5), true))
                .isInstanceOf(CannotAcquireLockException.class);
        assertThatThrownBy(() -> service.recoverWeeklyResult(1L, d(10, 5)))
                .isInstanceOf(CannotAcquireLockException.class);

        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(1L)).isEmpty();
    }

    @Test
    void 중복이_아닌_무결성_위반은_복구_경로에서도_오류로_올린다() {
        // T17 뒷부분. 미달성 행이 남아 있는데 저장이 실패한 것을 "이미 반영됨"으로 오인하면 복구가 조용히 사라진다(설계 11)
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(10, 5), false);
        doThrow(new DataIntegrityViolationException("다른 제약 위반"))
                .when(weeklyJudgmentRepository)
                .saveAndFlush(org.mockito.ArgumentMatchers.any());

        assertThatThrownBy(() -> service.recoverWeeklyResult(1L, d(10, 5)))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(
                        weeklyJudgmentRepository
                                .findByMemberIdAndWeekStartDate(1L, d(10, 5))
                                .orElseThrow()
                                .isAchieved())
                .isFalse();
    }

    @Test
    void 성장_시작과_하루_반영이_겹쳐도_두_스트릭이_모두_반영된다() throws Exception {
        // T15의 빠진 조합(리뷰 R2 F3). start 대 주간 반영은 위에 있고 start 대 하루 반영이 없었다
        interleave(
                () -> service.start(5L, d(9, 28)),
                () -> service.applyDailyResult(5L, d(10, 19), true),
                this::pauseBeforeMemberLock);

        assertThat(growthRecordRepository.findByMemberId(5L)).isPresent();
        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(5L, d(10, 19))).isTrue();
        assertThat(growth(5L).getDietStreak().getCurrent()).isEqualTo(1);

        interleave(
                () -> service.applyDailyResult(6L, d(10, 19), true),
                () -> service.start(6L, d(9, 28)),
                this::pauseBeforeMemberLock);

        assertThat(growthRecordRepository.findByMemberId(6L)).isPresent();
        assertThat(growth(6L).getDietStreak().getCurrent()).isEqualTo(1);
        // 최초 일일 판정은 그대로다(식단은 재판정이 없다)
        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(6L)).hasSize(1);
    }

    @Test
    void 계약을_어긴_입력은_잠금_행을_남기지_않고_거부된다() {
        // 리뷰 R1 F4·R2 F4. 거부될 입력이 부작용을 커밋해 두고 거부되면 안 된다
        assertThatThrownBy(() -> service.applyWeeklyResult(0L, d(10, 5), true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.applyWeeklyResult(null, d(10, 5), true))
                .isInstanceOf(IllegalArgumentException.class);
        // 10/14는 수요일이다
        assertThatThrownBy(() -> service.applyWeeklyResult(7L, d(10, 14), true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.recoverWeeklyResult(0L, d(10, 5)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.recoverWeeklyResult(7L, null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(memberLockRepository.findAll())
                .as("거부된 입력의 회원에는 잠금 행이 생기지 않는다")
                .noneSatisfy(lock -> assertThat(lock.getMemberId()).isIn(0L, 7L));
        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(7L)).isEmpty();
    }
}
