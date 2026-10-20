package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 그날 체중을 쓰는 짧은 트랜잭션. 같은 날짜에 동시에 두 요청이 오면 한쪽이 유일 제약에 걸리고, {@link WeightRecordService}가 새 트랜잭션으로 이
 * 메서드를 다시 부른다. 다시 부를 때는 먼저 커밋된 기록이 보여 체중 변경으로 끝난다(Member의 {@code MemberRegistrar}와 같은 방식).
 */
@Component
@RequiredArgsConstructor
public class WeightRecordWriter {

    private final WeightRecordRepository repository;

    /** 그날 기록이 있으면 체중을 바꾸고, 없으면 만든다. 범위와 미래 날짜는 모델이 확인한다(ADR-0016). */
    @Transactional
    public WeightRecordResult upsert(
            long memberId, LocalDate recordedOn, WeightKg weight, LocalDate today) {
        return repository
                .findByMemberIdAndRecordedOn(memberId, recordedOn)
                .map(
                        existing -> {
                            existing.changeWeight(weight);
                            return new WeightRecordResult(existing, false);
                        })
                .orElseGet(
                        () ->
                                new WeightRecordResult(
                                        repository.saveAndFlush(
                                                WeightRecord.record(
                                                        memberId, recordedOn, weight, today)),
                                        true));
    }
}
