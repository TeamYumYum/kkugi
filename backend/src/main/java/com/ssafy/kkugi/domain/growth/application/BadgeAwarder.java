package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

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
     * 조율만 한다. 여기에 트랜잭션을 두지 않는다.
     *
     * <p>트랜잭션을 두면 성장 조회의 읽기 트랜잭션 안에서 새 트랜잭션이 열려 한 요청이 연결을 둘 이상 쥔다. 연결 풀 크기만큼의 요청이 겹치면 바깥 연결을 반환하지
     * 못한 채 안쪽 연결을 기다려 모두 멈춘다(리뷰 R1 F1 · R2 F1). 그래서 트랜잭션이 없는 자리(컨트롤러)에서 부르고, 실제 읽기와 쓰기는 {@link
     * BadgeAwardStore}와 {@link GrowthRecorder}가 짧게 연다. 잠금 행 준비도 지급 전에 별도 트랜잭션으로 끝낸다.
     *
     * <p>저장 응답에 담을 수 있도록 이 호출이 새로 준 뱃지만 돌려준다. 다른 요청이 먼저 준 뱃지는 담지 않는다. 그래야 두 요청이 겹쳐도 한쪽만 알린다.
     *
     * @return 이 호출이 새로 지급한 뱃지. 준 것이 없으면 빈 목록
     */
    public List<GrowthBadge> awardIfEligible(Long memberId) {
        List<Badge> pending = new ArrayList<>(store.pending(memberId));
        List<Badge> pendingPr = store.pendingByConditionKind(memberId, "PR_COUNT");
        pending.addAll(pendingPr);
        if (pending.isEmpty()) {
            return List.of();
        }
        long personalRecordCount = pendingPr.isEmpty() ? 0 : workouts.personalRecordCount(memberId);
        LocalDate to = today.get();
        // 성장 기록이 없는 회원도 어제까지의 첫 기록을 받아야 한다. 오늘로 좁히면 어제 남긴 기록을 영영 못 본다(리뷰 R1 F2 · R2 F2)
        LocalDate startedOn =
                growthRecords
                        .findByMemberId(memberId)
                        .map(GrowthRecord::getStartedOn)
                        .orElse(to.minusDays(365));
        // 운동 조회가 양 끝을 포함해 최대 366일만 허용하므로 시작일을 제한한다.
        LocalDate from = startedOn.isAfter(to.minusDays(365)) ? startedOn : to.minusDays(365);
        List<GrowthBadge> awarded = new ArrayList<>();
        for (Badge badge : pending) {
            boolean eligible =
                    "PR_COUNT".equals(badge.getConditionKind())
                            ? personalRecordCount >= badge.getThreshold()
                            : switch (badge.getCategory()) {
                                case "DIET" ->
                                        meals.dailyNutritionTotals(memberId, from, to).stream()
                                                .anyMatch(day -> day.mealCount() > 0);
                                case "WORKOUT" -> !workouts.list(memberId, from, to).isEmpty();
                                default -> false;
                            };
            if (!eligible) {
                continue;
            }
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
