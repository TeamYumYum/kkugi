package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.DailyJudgment;
import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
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
 */
@Service
@RequiredArgsConstructor
public class GrowthRecorder {

    private final GrowthRecordRepository growthRecordRepository;
    private final DailyJudgmentRepository dailyJudgmentRepository;
    private final WeeklyJudgmentRepository weeklyJudgmentRepository;

    /** 이미 성장 기록이 있으면 아무것도 바꾸지 않는다. 먼저 보관된 판정 기록이 있으면 그 기록으로 센다(규칙 1, 13). */
    @Transactional
    public void start(Long memberId, LocalDate startedOn) {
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
     */
    @Transactional
    public void applyDaily(Long memberId, LocalDate goalDate, boolean achieved) {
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

    /** 주간 판정 결과를 반영한다. 규칙은 하루 판정과 같고 단위만 주다(규칙 8). */
    @Transactional
    public void applyWeekly(Long memberId, LocalDate weekStartDate, boolean achieved) {
        if (weeklyJudgmentRepository.existsByMemberIdAndWeekStartDate(memberId, weekStartDate)) {
            return;
        }
        Optional<GrowthRecord> growth = growthRecordRepository.findForJudgmentByMemberId(memberId);
        weeklyJudgmentRepository.saveAndFlush(
                WeeklyJudgment.record(memberId, weekStartDate, achieved));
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
