package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.DailyJudgment;
import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthMemberLockRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.StreakEntry;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgment;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgmentRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Growth 쓰기 한 번의 시도. 메서드마다 트랜잭션 하나이고, 재시도와 경합 뒤 판단은 트랜잭션 밖의 {@link GrowthService}가 맡는다(플랜 설계 결정 9).
 *
 * <p>판정 반영은 판정 기록과 성장 기록 두 애그리거트를 한 트랜잭션에 쓴다. 같은 날짜·주의 중복을 DB 유일 제약으로 막으려면 판정 기록 저장과 스트릭 갱신이 함께
 * 커밋되거나 함께 취소되어야 하기 때문이다(모델 문서 3장).
 *
 * <p>모든 쓰기 경로는 회원별 잠금 행을 <b>가장 먼저</b> 잡은 뒤에 판정 이력과 성장 기록을 같은 트랜잭션에서 쓴다(S15P31E101-225 설계 9·10). 잠금을
 * 먼저 잡아야 성장 기록이 아직 없는 순간에도 같은 회원의 처리가 겹치지 않는다. 잠금 뒤의 읽기·쓰기 순서는 경로마다 다르지만, 잠금이 회원별로 직렬화하므로 그 차이가 결과를
 * 바꾸지 않는다. 잠금 행은 {@link GrowthMemberLocks}가 미리 만들어 둔다.
 */
@Service
@RequiredArgsConstructor
public class GrowthRecorder {

    private final GrowthRecordRepository growthRecordRepository;
    private final DailyJudgmentRepository dailyJudgmentRepository;
    private final WeeklyJudgmentRepository weeklyJudgmentRepository;
    private final GrowthMemberLockRepository memberLockRepository;

    /** 이미 성장 기록이 있으면 아무것도 바꾸지 않는다. 먼저 보관된 판정 기록이 있으면 그 기록으로 센다(규칙 1, 13). */
    @Transactional
    public void start(Long memberId, LocalDate startedOn) {
        lockMember(memberId);
        if (growthRecordRepository.existsByMemberId(memberId)) {
            return;
        }
        growthRecordRepository.saveAndFlush(
                GrowthRecord.start(
                        memberId, startedOn, dailyHistory(memberId), weeklyHistory(memberId)));
    }

    /**
     * 하루 판정 결과를 반영한다. 이미 그 날짜의 기록이 있으면 무시한다(규칙 7). 가장 늦은 판정 날짜보다 이른 날짜도 기록하고 전체로 다시 센다(규칙 5). 성장
     * 기록이 없으면 판정 기록만 남긴다(규칙 13).
     *
     * <p>식단은 같은 날짜의 최초 판정만 쓰고 재판정이 없다. 운동과 달리 복구 경로를 두지 않는다(Q-GROWTH-13 식단 항목).
     */
    @Transactional
    public void applyDaily(Long memberId, LocalDate goalDate, boolean achieved) {
        lockMember(memberId);
        if (dailyJudgmentRepository.existsByMemberIdAndGoalDate(memberId, goalDate)) {
            return;
        }
        Optional<GrowthRecord> growth = growthRecordRepository.findForJudgmentByMemberId(memberId);
        dailyJudgmentRepository.saveAndFlush(DailyJudgment.record(memberId, goalDate, achieved));
        growth.ifPresent(
                record -> {
                    record.recountDiet(dailyHistory(memberId));
                    growthRecordRepository.save(record);
                });
    }

    /** 주간 판정 결과를 반영한다. 규칙은 하루 판정과 같고 단위만 주다(규칙 8). 같은 주의 일반 결과가 또 오면 무시한다. */
    @Transactional
    public void applyWeekly(Long memberId, LocalDate weekStartDate, boolean achieved) {
        lockMember(memberId);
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
        lockMember(memberId);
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
     * 그 회원의 Growth 처리 순서를 잡는다. 같은 회원의 다른 처리가 돌고 있으면 그쪽이 커밋할 때까지 기다린다.
     *
     * <p>잠금 행은 업무 트랜잭션에 들어오기 전에 {@link GrowthMemberLocks}가 만들어 둔다. 그래도 없다면 호출 순서가 어긋난 것이므로 조용히 넘기지
     * 않는다.
     */
    private void lockMember(Long memberId) {
        memberLockRepository
                .findForUpdateByMemberId(memberId)
                .orElseThrow(
                        () ->
                                new IllegalStateException(
                                        "Growth 처리 잠금 행이 없다. memberId=" + memberId));
    }

    /** 성장 기록이 없으면 판정 기록만 남긴다. 이후 start가 보관된 이력 전체로 센다(규칙 13). */
    private void recountWorkout(Optional<GrowthRecord> growth, Long memberId) {
        growth.ifPresent(
                record -> {
                    record.recountWorkout(weeklyHistory(memberId));
                    growthRecordRepository.save(record);
                });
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
