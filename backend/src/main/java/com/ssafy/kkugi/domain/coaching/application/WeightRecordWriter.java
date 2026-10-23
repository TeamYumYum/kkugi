package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.event.WeightRecorded;
import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 그날 체중을 쓰는 짧은 트랜잭션. 같은 날짜에 동시에 두 요청이 오면 한쪽이 유일 제약에 걸리고, {@link WeightRecordService}가 새 트랜잭션으로 이
 * 메서드를 다시 부른다. 다시 부를 때는 먼저 커밋된 기록이 보여 체중 변경으로 끝난다(Member의 {@code MemberRegistrar}와 같은 방식).
 *
 * <p>저장한 뒤 {@link WeightRecorded}를 발행한다. 경합의 첫 시도는 {@code saveAndFlush}에서 실패해 발행까지 가지 않고, 발행이 있었더라도
 * 커밋되지 않은 트랜잭션의 이벤트는 전달되지 않는다. 그래서 요청마다 한 번만 전달된다. 저장을 커밋 때로 미루는 변경(flush 없는 {@code save})을 하면 이
 * 순서를 다시 확인한다.
 */
@Component
@RequiredArgsConstructor
public class WeightRecordWriter {

    private final WeightRecordRepository repository;
    private final ApplicationEventPublisher eventPublisher;

    /** 그날 기록이 있으면 체중을 바꾸고, 없으면 만든다. 범위와 미래 날짜는 모델이 확인한다(ADR-0016). */
    @Transactional
    public WeightRecordResult upsert(
            long memberId, LocalDate recordedOn, WeightKg weight, LocalDate today) {
        WeightRecordResult result =
                repository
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
                                                                memberId,
                                                                recordedOn,
                                                                weight,
                                                                today)),
                                                true));
        boolean latest = !repository.existsByMemberIdAndRecordedOnAfter(memberId, recordedOn);
        eventPublisher.publishEvent(
                new WeightRecorded(memberId, recordedOn, weight.getValue(), latest));
        return result;
    }
}
