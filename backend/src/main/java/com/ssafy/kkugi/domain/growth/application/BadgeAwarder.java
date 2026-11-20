package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class BadgeAwarder {
    private final BadgeAwardStore store;
    private final GrowthRecorder recorder;
    private final GrowthMemberLocks memberLocks;
    private final GrowthRecordRepository growthRecords;
    private final MealQueryService meals;
    private final WorkoutRecordQueryService workouts;
    private final GrowthToday today;
    private final GrowthAwardTime awardTime;

    /**
     * 지금 줄 수 있는 뱃지를 고르고 준다. 여기에 트랜잭션을 두지 않는다. {@link #eligible}과 {@link #award}를 이어 부른다.
     *
     * <p>트랜잭션을 두면 그 트랜잭션 안에서 새 트랜잭션이 열려 한 요청이 연결을 둘 이상 쥔다. 연결 풀 크기만큼의 요청이 겹치면 바깥 연결을 반환하지 못한 채 안쪽
     * 연결을 기다려 모두 멈춘다(리뷰 R1 F1 · R2 F1). 그래서 트랜잭션이 없는 자리에서 부르고, 실제 읽기와 쓰기는 {@link BadgeAwardStore}와
     * {@link GrowthRecorder}가 짧게 연다. 잠금 행 준비도 지급 전에 별도 트랜잭션으로 끝낸다.
     *
     * <p>이 호출이 새로 준 뱃지만 돌려준다. 다른 요청이 먼저 준 뱃지는 담지 않는다.
     *
     * @return 이 호출이 새로 지급한 뱃지. 준 것이 없으면 빈 목록
     */
    public List<GrowthBadge> awardIfEligible(Long memberId) {
        return award(memberId, eligible(memberId));
    }

    /**
     * 아직 받지 않았고 조건을 채운 뱃지를 고른다. 읽기만 하고 트랜잭션 애너테이션을 두지 않는다.
     *
     * <p>서버 시작 처리({@link BadgeBackfillService})가 기존 회원마다 부른다(S15P31E101-790 플랜 D12). 성장 조회는 뱃지를
     * 지급하지 않으므로 이 확인을 부르지 않는다. 바깥 트랜잭션 없이 부르므로 읽기마다 짧은 트랜잭션이 열린다.
     *
     * @return 지금 줄 수 있는 뱃지. 없으면 빈 목록
     */
    public List<Badge> eligible(Long memberId) {
        List<Badge> pending = new ArrayList<>(store.pending(memberId));
        List<Badge> pendingVolume = store.pendingByConditionKind(memberId, "VOLUME_KG");
        List<Badge> pendingProtein = store.pendingByConditionKind(memberId, "PROTEIN_G");
        pending.addAll(pendingVolume);
        pending.addAll(pendingProtein);
        if (pending.isEmpty()) {
            return List.of();
        }
        long totalVolumeKg = pendingVolume.isEmpty() ? 0 : workouts.totalVolumeKg(memberId);
        BigDecimal totalProteinG =
                pendingProtein.isEmpty() ? BigDecimal.ZERO : meals.totalProteinG(memberId);
        LocalDate to = today.get();
        // 성장 기록이 없는 회원도 어제까지의 첫 기록을 받아야 한다. 오늘로 좁히면 어제 남긴 기록을 영영 못 본다(리뷰 R1 F2 · R2 F2)
        LocalDate startedOn =
                growthRecords
                        .findByMemberId(memberId)
                        .map(GrowthRecord::getStartedOn)
                        .orElse(to.minusDays(365));
        // 운동 조회가 양 끝을 포함해 최대 366일만 허용하므로 시작일을 제한한다.
        LocalDate from = startedOn.isAfter(to.minusDays(365)) ? startedOn : to.minusDays(365);
        List<Badge> eligible = new ArrayList<>();
        for (Badge badge : pending) {
            boolean met =
                    switch (badge.getConditionKind()) {
                        case "VOLUME_KG" -> totalVolumeKg >= badge.getThreshold();
                        case "PROTEIN_G" ->
                                totalProteinG.compareTo(BigDecimal.valueOf(badge.getThreshold()))
                                        >= 0;
                        default ->
                                switch (badge.getCategory()) {
                                    case "DIET" ->
                                            meals.dailyNutritionTotals(memberId, from, to).stream()
                                                    .anyMatch(day -> day.mealCount() > 0);
                                    case "WORKOUT" -> !workouts.list(memberId, from, to).isEmpty();
                                    default -> false;
                                };
                    };
            if (met) {
                eligible.add(badge);
            }
        }
        return List.copyOf(eligible);
    }

    /**
     * 누적 조건 하나({@code VOLUME_KG} 또는 {@code PROTEIN_G})에서 지금 줄 수 있는 뱃지를 고른다. 기록 이벤트 핸들러의 지급({@link
     * RecordBadgeAwardService})이 쓴다(S15P31E101-743, S15P31E101-790).
     *
     * <p>미지급 단계가 없으면 합계를 읽지 않는다. 단백질은 최고 단계(50,000g)가 높아 대부분의 회원이 기록 이벤트마다 합계를 읽는다. 합계를 DB 집계로 바꾸는
     * 일은 후속이다(리뷰 R1 F3 · R2 F3).
     *
     * @return 지금 줄 수 있는 뱃지. 없거나 모르는 조건이면 빈 목록
     */
    public List<Badge> eligibleCumulative(Long memberId, String conditionKind) {
        // 낮은 단계부터 준다. 조회에 순서가 없어 지급과 알림 순서가 흔들렸다(리뷰 R2 F6)
        List<Badge> pending =
                store.pendingByConditionKind(memberId, conditionKind).stream()
                        .sorted(Comparator.comparingInt(Badge::getThreshold))
                        .toList();
        if (pending.isEmpty()) {
            return List.of();
        }
        return switch (conditionKind) {
            case "VOLUME_KG" -> {
                long total = workouts.totalVolumeKg(memberId);
                yield pending.stream().filter(badge -> total >= badge.getThreshold()).toList();
            }
            case "PROTEIN_G" -> {
                BigDecimal total = meals.totalProteinG(memberId);
                yield pending.stream()
                        .filter(
                                badge ->
                                        total.compareTo(BigDecimal.valueOf(badge.getThreshold()))
                                                >= 0)
                        .toList();
            }
            default -> List.of();
        };
    }

    /**
     * {@link #eligible}이 고른 뱃지를 준다. 바깥 트랜잭션 안에서 부르지 않는다.
     *
     * <p>잠금 행 준비와 지급은 각자 짧은 트랜잭션을 연다. 둘 다 유일 제약 경합을 예외로 받아 넘기는데, 그 예외는 트랜잭션을 롤백 전용으로 만든다. 바깥 트랜잭션
     * 안에서 나면 바깥 트랜잭션까지 실패하고, 안에서 새 트랜잭션을 열면 한 요청이 커넥션을 둘 쥔다(S15P31E101-454 결함 1). 그래서 트랜잭션이 열려 있으면
     * 바로 실패한다.
     *
     * @return 이 호출이 새로 지급한 뱃지. 준 것이 없으면 빈 목록
     */
    public List<GrowthBadge> award(Long memberId, List<Badge> badges) {
        if (badges.isEmpty()) {
            return List.of();
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("뱃지 지급은 바깥 트랜잭션 없이 불러야 한다. memberId=" + memberId);
        }
        List<GrowthBadge> awarded = new ArrayList<>();
        for (Badge badge : badges) {
            if (!memberLocks.prepare(memberId)) {
                // 잠금 행이 사라졌다면 그 회원의 Growth 자료가 정리된 뒤다. 더 줄 것이 없다
                return List.copyOf(awarded);
            }
            LocalDateTime earnedAt = awardTime.now();
            try {
                if (recorder.award(memberId, badge, earnedAt)) {
                    awarded.add(GrowthBadge.awarded(badge, earnedAt));
                }
            } catch (DataIntegrityViolationException e) {
                // 동시 지급의 유일 제약 경합만 무시하고 다른 저장 실패는 드러낸다.
                // 경합에 진 건은 남이 준 것이므로 새로 받은 목록에 넣지 않는다.
                if (!store.exists(memberId, badge.getId())) {
                    throw e;
                }
            }
        }
        return List.copyOf(awarded);
    }
}
