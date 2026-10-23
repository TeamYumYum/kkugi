package com.ssafy.kkugi.domain.coaching.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.event.WeightRecorded;
import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

// 플랜 S15P31E101-230 T1~T4. 저장할 때마다 체중 기록 사실을 발행하고, 가장 늦은 날짜 기록인지를 싣는다. 실제 쿼리는 T4b, 커밋 뒤 전달은 T4c가
// 본다.
class WeightRecordWriterTest {

    private static final long MEMBER = 1L;
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 22);

    private final WeightRecordRepository repository = mock(WeightRecordRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final WeightRecordWriter writer = new WeightRecordWriter(repository, publisher);

    private static WeightKg kg(String value) {
        return WeightKg.of(new BigDecimal(value));
    }

    @Test
    void publishesWeightRecordedOnCreate() {
        given(repository.findByMemberIdAndRecordedOn(MEMBER, TODAY)).willReturn(Optional.empty());
        given(repository.saveAndFlush(any())).willAnswer(call -> call.getArgument(0));
        given(repository.existsByMemberIdAndRecordedOnAfter(MEMBER, TODAY)).willReturn(false);

        writer.upsert(MEMBER, TODAY, kg("65.0"), TODAY);

        verify(publisher)
                .publishEvent(new WeightRecorded(MEMBER, TODAY, new BigDecimal("65.00"), true));
    }

    @Test
    void publishesOnReplace() {
        given(repository.findByMemberIdAndRecordedOn(MEMBER, TODAY))
                .willReturn(Optional.of(WeightRecord.record(MEMBER, TODAY, kg("65.0"), TODAY)));
        given(repository.existsByMemberIdAndRecordedOnAfter(MEMBER, TODAY)).willReturn(false);

        writer.upsert(MEMBER, TODAY, kg("64.5"), TODAY);

        verify(publisher)
                .publishEvent(new WeightRecorded(MEMBER, TODAY, new BigDecimal("64.50"), true));
    }

    @Test
    void olderDateIsNotLatest() {
        LocalDate past = TODAY.minusDays(2);
        given(repository.findByMemberIdAndRecordedOn(MEMBER, past)).willReturn(Optional.empty());
        given(repository.saveAndFlush(any())).willAnswer(call -> call.getArgument(0));
        given(repository.existsByMemberIdAndRecordedOnAfter(MEMBER, past)).willReturn(true);

        writer.upsert(MEMBER, past, kg("70.0"), TODAY);

        verify(publisher)
                .publishEvent(new WeightRecorded(MEMBER, past, new BigDecimal("70.00"), false));
    }

    @Test
    void latestIgnoresOtherMembers() {
        // 다른 회원의 늦은 기록은 저장소 쿼리가 회원으로 거른다(T4b). 이 회원에게 늦은 기록이 없으면 지난 날짜여도 가장 최근이다
        LocalDate past = TODAY.minusDays(2);
        given(repository.findByMemberIdAndRecordedOn(MEMBER, past)).willReturn(Optional.empty());
        given(repository.saveAndFlush(any())).willAnswer(call -> call.getArgument(0));
        given(repository.existsByMemberIdAndRecordedOnAfter(MEMBER, past)).willReturn(false);

        writer.upsert(MEMBER, past, kg("70.0"), TODAY);

        verify(publisher)
                .publishEvent(new WeightRecorded(MEMBER, past, new BigDecimal("70.00"), true));
    }
}
