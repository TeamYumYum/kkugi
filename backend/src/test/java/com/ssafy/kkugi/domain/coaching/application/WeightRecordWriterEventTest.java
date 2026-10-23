package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;

import com.ssafy.kkugi.domain.coaching.event.WeightRecorded;
import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.event.TransactionalEventListener;

// 플랜 S15P31E101-230 T4c. 체중 기록 사실은 커밋된 저장마다 한 번 전달된다. 같은 날 경합으로 첫 시도가 유일 제약에 걸려도 서비스가 다시 쓴
// 쪽만 전달되어 요청마다 한 번이다(리뷰 R2 F1: 서비스의 다시 쓰기와 실제 writer를 함께 거친다).
// 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 전달이 실제로 일어난다. 만든 행은 끝나고 지운다.
@SpringBootTest
class WeightRecordWriterEventTest {

    private static final long MEMBER = 960_001L;
    private static final LocalDate DAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
    private static final List<WeightRecorded> COMMITTED = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class CommittedEvents {
        @Bean
        Object committedWeightEvents() {
            return new Object() {
                @TransactionalEventListener
                public void on(WeightRecorded event) {
                    COMMITTED.add(event);
                }
            };
        }
    }

    @MockitoSpyBean private WeightRecordWriter writer;
    @Autowired private WeightRecordService service;
    @Autowired private WeightRecordRepository repository;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        repository.findByMemberIdAndRecordedOn(MEMBER, DAY).ifPresent(repository::delete);
        COMMITTED.clear();
    }

    private static WeightKg kg(String value) {
        return WeightKg.of(new BigDecimal(value));
    }

    @Test
    void retryAfterUniqueViolationPublishesOnce() {
        // 첫 시도가 유일 제약에 걸린 것처럼 실패하고, 서비스가 다시 부르면 실제 writer가 저장·발행한다
        doThrow(new DataIntegrityViolationException("같은 날 경합"))
                .doCallRealMethod()
                .when(writer)
                .upsert(anyLong(), any(), any(), any());

        service.record(MEMBER, DAY, new BigDecimal("65.0"));

        assertThat(COMMITTED)
                .containsExactly(new WeightRecorded(MEMBER, DAY, new BigDecimal("65.00"), true));
        assertThat(repository.findByMemberIdAndRecordedOn(MEMBER, DAY)).isPresent();
    }

    @Test
    void committedUpsertsPublishOnceEach() {
        writer.upsert(MEMBER, DAY, kg("65.0"), DAY);
        writer.upsert(MEMBER, DAY, kg("64.5"), DAY);

        assertThat(COMMITTED)
                .containsExactly(
                        new WeightRecorded(MEMBER, DAY, new BigDecimal("65.00"), true),
                        new WeightRecorded(MEMBER, DAY, new BigDecimal("64.50"), true));
    }
}
