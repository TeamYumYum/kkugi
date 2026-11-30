package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.event.CumulativeBadgeAwarded;
import com.ssafy.kkugi.domain.growth.event.FirstRecordBadgeAwarded;
import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.growth.model.BadgeStreakKind;
import com.ssafy.kkugi.domain.growth.model.DailyJudgment;
import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthMemberLockRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.MemberBadge;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import com.ssafy.kkugi.domain.growth.model.StreakEntry;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgment;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgmentRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.member.application.MemberSyntheticQueryService;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Growth 쓰기 한 번의 시도. 메서드마다 트랜잭션 하나이고, 재시도와 경합 뒤 판단은 트랜잭션 밖의 {@link GrowthService}가 맡는다(플랜 설계 결정 9).
 *
 * <p>판정 반영은 판정 기록과 성장 기록을 한 트랜잭션에 쓴다. 식단과 운동 마일스톤의 신규 획득 사실도 같은 트랜잭션에서 저장한다. 같은 날짜·주의 중복을 DB 유일
 * 제약으로 막고 지급 누락을 피하려면 판정 기록 저장, 스트릭 갱신과 획득 저장이 함께 커밋되거나 함께 취소되어야 한다(모델 문서 3장·8.5절).
 *
 * <p>모든 쓰기 경로는 회원별 잠금 행을 <b>가장 먼저</b> 잡은 뒤에 판정 이력과 성장 기록을 같은 트랜잭션에서 쓴다(S15P31E101-225 설계 9·10). 잠금을
 * 먼저 잡아야 성장 기록이 아직 없는 순간에도 같은 회원의 처리가 겹치지 않는다. 잠금 뒤의 읽기·쓰기 순서는 경로마다 다르지만, 잠금이 회원별로 직렬화하므로 그 차이가 결과를
 * 바꾸지 않는다. 잠금 행은 {@link GrowthMemberLocks}가 미리 만들어 둔다.
 *
 * <p>첫 기록 뱃지(S15P31E101-801)와 누적 뱃지(S15P31E101-804)는 지급과 함께 알림함 발행 기록을 남긴다. 마일스톤 뱃지는 기존 {@link
 * BadgeNotifier}를 부른다.
 *
 * <p>잠금을 잡은 직후 그 회원이 탈퇴했는지 Member 공개 조회로 확인한다(플랜 S15P31E101-285 D8·D9). 탈퇴 회원이면 쓰지 않고 그 회원의 Growth
 * 행을 모두 지운다. 탈퇴 삭제가 끝난 뒤 늦게 도착한 판정이 잠금 행과 판정 기록을 다시 만들지 않게 하기 위해서다. 확인이 회원별 잠금 안에서 일어나므로, 판정이 먼저
 * 잠금을 잡으면 탈퇴 삭제가 그 판정의 행까지 지우고, 탈퇴 삭제가 먼저 잡으면 뒤의 판정은 이미 커밋된 탈퇴를 읽는다.
 */
@Service
@RequiredArgsConstructor
public class GrowthRecorder {

    private final GrowthRecordRepository growthRecordRepository;
    private final DailyJudgmentRepository dailyJudgmentRepository;
    private final WeeklyJudgmentRepository weeklyJudgmentRepository;
    private final GrowthMemberLockRepository memberLockRepository;
    private final MemberOnboardingStatus memberStatus;
    private final MemberSyntheticQueryService syntheticMembers;
    private final BadgeRepository badgeRepository;
    private final MemberBadgeRepository memberBadgeRepository;
    private final GrowthAwardTime awardTime;
    private final BadgeNotifier badgeNotifier;
    private final DurableEventPublisher events;

    /** 누적 뱃지 조건. 첫 기록과 누적은 발행 기록으로 알리고, 마일스톤은 {@code awardMilestones}가 알린다. PR 뱃지는 알리지 않는다(B10). */
    private static final Set<String> CUMULATIVE_KINDS = Set.of("VOLUME_KG", "PROTEIN_G");

    /**
     * 탈퇴 정리와 같은 잠금 안에서 확인해야 삭제된 획득 사실을 다시 만들지 않는다.
     *
     * @return 이 호출이 획득 사실을 저장했으면 true. 탈퇴한 회원이라 저장하지 않았으면 false
     */
    @Transactional
    public boolean award(Long memberId, Badge badge, LocalDateTime earnedAt) {
        if (!lockActiveMember(memberId)) {
            return false;
        }
        memberBadgeRepository.saveAndFlush(MemberBadge.award(memberId, badge, earnedAt));
        if ("FIRST_RECORD".equals(badge.getConditionKind())) {
            boolean syntheticMember = syntheticMembers.isSynthetic(memberId);
            events.publish(
                    new FirstRecordBadgeAwarded(
                            memberId, badge.getId(), badge.getName(), syntheticMember));
        } else if (CUMULATIVE_KINDS.contains(badge.getConditionKind())) {
            // 알림함 기록을 획득 행과 같은 트랜잭션의 발행 기록으로 남긴다. 커밋 뒤 콜백으로 남기면 커밋 직후 서버가 꺼질 때 알림이
            // 사라진다(S15P31E101-804)
            boolean syntheticMember = syntheticMembers.isSynthetic(memberId);
            events.publish(
                    new CumulativeBadgeAwarded(
                            memberId, badge.getId(), badge.getName(), syntheticMember));
        }
        return true;
    }

    /** 이미 성장 기록이 있으면 아무것도 바꾸지 않는다. 먼저 보관된 판정 기록이 있으면 그 기록으로 센다(규칙 1, 13). */
    @Transactional
    public void start(Long memberId, LocalDate startedOn) {
        if (!lockActiveMember(memberId)) {
            return;
        }
        if (growthRecordRepository.existsByMemberId(memberId)) {
            return;
        }
        GrowthRecord record =
                GrowthRecord.start(
                        memberId, startedOn, dailyHistory(memberId), weeklyHistory(memberId));
        growthRecordRepository.saveAndFlush(record);
        awardDietMilestones(record);
        awardWorkoutMilestones(record);
    }

    /**
     * 하루 판정 결과를 반영한다. 이미 그 날짜의 기록이 있으면 무시한다(규칙 7). 가장 늦은 판정 날짜보다 이른 날짜도 기록하고 전체로 다시 센다(규칙 5). 성장
     * 기록이 없으면 판정 기록만 남긴다(규칙 13).
     *
     * <p>식단은 같은 날짜의 최초 판정만 쓰고 재판정이 없다. 운동과 달리 복구 경로를 두지 않는다(Q-GROWTH-13 식단 항목).
     */
    @Transactional
    public void applyDaily(Long memberId, LocalDate goalDate, boolean achieved) {
        if (!lockActiveMember(memberId)) {
            return;
        }
        if (dailyJudgmentRepository.existsByMemberIdAndGoalDate(memberId, goalDate)) {
            return;
        }
        Optional<GrowthRecord> growth = growthRecordRepository.findForJudgmentByMemberId(memberId);
        dailyJudgmentRepository.saveAndFlush(DailyJudgment.record(memberId, goalDate, achieved));
        growth.ifPresent(
                record -> {
                    record.recountDiet(dailyHistory(memberId));
                    growthRecordRepository.save(record);
                    awardDietMilestones(record);
                });
    }

    /** 주간 판정 결과를 반영한다. 규칙은 하루 판정과 같고 단위만 주다(규칙 8). 같은 주의 일반 결과가 또 오면 무시한다. */
    @Transactional
    public void applyWeekly(Long memberId, LocalDate weekStartDate, boolean achieved) {
        if (!lockActiveMember(memberId)) {
            return;
        }
        if (weeklyJudgmentRepository.existsByMemberIdAndWeekStartDate(memberId, weekStartDate)) {
            return;
        }
        Optional<GrowthRecord> growth = growthRecordRepository.findForJudgmentByMemberId(memberId);
        weeklyJudgmentRepository.saveAndFlush(
                WeeklyJudgment.record(memberId, weekStartDate, achieved));
        recountWorkout(growth, memberId);
    }

    /**
     * 운영이 확인한 문의 복구를 반영한다(W15, 설계 4·6). 일반 결과와 달리 같은 주의 기존 행을 <b>갱신한다</b>. 행을 더 쌓지 않는다(2.2절 14번).
     *
     * <p>이미 달성인 주는 아무것도 바꾸지 않는다. 같은 복구를 몇 번 보내도 결과가 같다(T7). 그 주의 결과가 아직 없으면 달성으로 새로 보관한다. 복구가 일반
     * 결과보다 먼저 도착할 수 있기 때문이다(T9).
     *
     * <p>뒤늦게 도착한 일반 미달성 결과가 복구를 덮지 못하는 것은 {@link #applyWeekly}가 그 주의 행이 이미 있으면 아무것도 바꾸지 않기
     * 때문이다(W17, T8). {@code result_kind}는 그 달성이 어디에서 왔는지를 남기는 칸이며 보호 장치가 아니다. 이미 달성인 주에 복구가 오면 바꿀
     * 것이 없어 {@code INITIAL}로 남는다.
     */
    @Transactional
    public void recoverWeekly(Long memberId, LocalDate weekStartDate) {
        if (!lockActiveMember(memberId)) {
            return;
        }
        Optional<WeeklyJudgment> stored =
                weeklyJudgmentRepository.findByMemberIdAndWeekStartDate(memberId, weekStartDate);
        if (stored.isPresent()) {
            if (!stored.get().recover()) {
                return;
            }
            weeklyJudgmentRepository.saveAndFlush(stored.get());
        } else {
            weeklyJudgmentRepository.saveAndFlush(
                    WeeklyJudgment.recovered(memberId, weekStartDate));
        }
        recountWorkout(growthRecordRepository.findForJudgmentByMemberId(memberId), memberId);
    }

    /**
     * 탈퇴한 회원의 Growth 데이터를 지운다(REQ-MEMBER-10, Q-NF-04, 플랜 S15P31E101-285 D7). 판정 반영과 같은 순서로 잠금 행을 먼저
     * 잡는다. 잠금을 쥔 판정이 있으면 그 커밋을 기다렸다가 판정이 쓴 행까지 지운다. 잠금 행 자신은 마지막에 지운다. 지울 행이 없어도 실패하지 않는다.
     *
     * <p>탈퇴 이벤트가 근거이므로 여기서는 탈퇴 여부를 다시 확인하지 않는다.
     */
    @Transactional
    public void erase(Long memberId) {
        memberLockRepository.findForUpdateByMemberId(memberId);
        eraseLocked(memberId);
    }

    /**
     * 그 회원의 Growth 처리 순서를 잡고, 탈퇴하지 않은 회원이면 참을 돌려준다. 같은 회원의 다른 처리가 돌고 있으면 그쪽이 커밋할 때까지 기다린다.
     *
     * <p>탈퇴한 회원이면 쓰지 않고 그 회원의 Growth 행을 모두 지운 뒤 거짓을 돌려준다(S15P31E101-285 D8). 기다리는 동안 탈퇴 삭제가 잠금 행을
     * 지웠으면 잠금 행이 비어 있다. 이때도 탈퇴 회원이므로 조용히 끝낸다(D9).
     *
     * <p>잠금 행은 업무 트랜잭션에 들어오기 전에 {@link GrowthMemberLocks}가 만들어 둔다. 탈퇴하지 않은 회원인데 없다면 호출 순서가 어긋난 것이므로
     * 조용히 넘기지 않는다.
     */
    private boolean lockActiveMember(Long memberId) {
        boolean locked = memberLockRepository.findForUpdateByMemberId(memberId).isPresent();
        if (memberStatus.isWithdrawn(memberId)) {
            eraseLocked(memberId);
            return false;
        }
        if (!locked) {
            throw new IllegalStateException("Growth 처리 잠금 행이 없다. memberId=" + memberId);
        }
        return true;
    }

    /** 잠금을 잡은 트랜잭션에서 획득 기록, 판정 기록, 성장 기록, 잠금 행 순서로 지운다. */
    private void eraseLocked(Long memberId) {
        memberBadgeRepository.deleteAllOfMember(memberId);
        dailyJudgmentRepository.deleteAllOfMember(memberId);
        weeklyJudgmentRepository.deleteAllOfMember(memberId);
        growthRecordRepository.deleteAllOfMember(memberId);
        memberLockRepository.deleteAllOfMember(memberId);
    }

    /**
     * 성장 기록이 없으면 판정 기록만 남긴다. 이후 start가 보관된 이력 전체로 센다(규칙 13). 성장 기록이 있으면 다시 센 최장 주수로 운동 마일스톤을 같은
     * 트랜잭션에서 지급한다(모델 문서 8.2절·8.5절).
     */
    private void recountWorkout(Optional<GrowthRecord> growth, Long memberId) {
        growth.ifPresent(
                record -> {
                    record.recountWorkout(weeklyHistory(memberId));
                    growthRecordRepository.save(record);
                    awardWorkoutMilestones(record);
                });
    }

    private void awardDietMilestones(GrowthRecord record) {
        awardMilestones(record, BadgeStreakKind.DIET, record.getDietStreak().getLongest());
    }

    private void awardWorkoutMilestones(GrowthRecord record) {
        awardMilestones(record, BadgeStreakKind.WORKOUT, record.getWorkoutStreak().getLongest());
    }

    /**
     * Grants in the same transaction and member lock as the judgment and streak.
     *
     * <p>최장 스트릭으로 판단하고 기준 이하의 미지급 단계를 모두 지급한다(B3). 최장은 줄지 않으므로 식단과 운동의 셈법이 같다. 저장된 정의가 그 묶음의 문턱 전부와
     * 같은지 먼저 본다. 시드 누락을 조용히 넘기면 지급이 말없이 빠지기 때문이다.
     */
    private void awardMilestones(GrowthRecord record, BadgeStreakKind kind, int longest) {
        if (longest < kind.lowestThreshold()) {
            return;
        }
        List<Badge> definitions =
                badgeRepository.findAllByCategoryAndConditionKindOrderByThresholdAsc(
                        kind.getCategory(), kind.getConditionKind());
        if (!definitions.stream().map(Badge::getThreshold).toList().equals(kind.getThresholds())) {
            throw new IllegalStateException(
                    "Milestone definitions are missing or invalid: " + kind);
        }
        LocalDateTime earnedAt = awardTime.now();
        for (Badge badge : definitions) {
            if (badge.qualifiesStreak(kind, longest)
                    && !memberBadgeRepository.existsByMemberIdAndBadgeId(
                            record.getMemberId(), badge.getId())) {
                memberBadgeRepository.saveAndFlush(
                        MemberBadge.awardStreak(
                                record.getMemberId(), badge, kind, longest, earnedAt));
                badgeNotifier.notifyAwarded(record.getMemberId(), badge.getId(), badge.getName());
            }
        }
    }

    private List<StreakEntry> dailyHistory(Long memberId) {
        return dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(memberId).stream()
                .map(DailyJudgment::toEntry)
                .toList();
    }

    private List<StreakEntry> weeklyHistory(Long memberId) {
        return weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(memberId).stream()
                .map(WeeklyJudgment::toEntry)
                .toList();
    }
}
