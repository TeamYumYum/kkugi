package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 withdrawn-member-events T1~T5
@SpringBootTest
class MemberEventPublicationsTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 29, 12, 0);
    private static final long WITHDRAWN = 71L;
    private static final long OTHER = 72L;

    @Autowired private MemberEventPublications publications;
    @Autowired private EventPublicationRepository repository;
    @Autowired private DurableEventHandlerRegistry registry;
    @Autowired private PlatformTransactionManager transactionManager;

    @BeforeEach
    @AfterEach
    void clear() {
        repository.deleteAllInBatch();
    }

    private static EventPublication row(long memberId, Consumer<EventPublication> state) {
        EventPublication row =
                EventPublication.record(
                        "test.Event", "test.handler", "{\"memberId\":" + memberId + "}", NOW);
        state.accept(row);
        return row;
    }

    private static void processed(EventPublication row) {
        row.markProcessed(NOW);
    }

    // T1, T4
    @Test
    void 탈퇴_회원의_처리된_줄과_멈춘_줄을_지우고_다시_돌려도_결과가_같다() {
        repository.save(row(WITHDRAWN, MemberEventPublicationsTest::processed));
        repository.save(row(WITHDRAWN, EventPublication::stop));
        Long other = repository.save(row(OTHER, MemberEventPublicationsTest::processed)).getId();

        assertThat(publications.erase(List.of(WITHDRAWN))).isEqualTo(2);
        assertThat(publications.erase(List.of(WITHDRAWN))).isZero();

        assertThat(repository.findAll()).extracting(EventPublication::getId).containsExactly(other);
    }

    // T2
    @Test
    void 아직_전달할_줄은_남기고_처리된_뒤에_지운다() {
        EventPublication pending = repository.save(row(WITHDRAWN, row -> {}));

        assertThat(publications.erase(List.of(WITHDRAWN))).isZero();
        assertThat(repository.findById(pending.getId())).isPresent();

        pending.markProcessed(NOW);
        repository.save(pending);
        assertThat(publications.erase(List.of(WITHDRAWN))).isEqualTo(1);
    }

    // 읽은 뒤에 사람이 되살린 줄은 지우지 않는다
    @Test
    void 삭제_직전에_상태를_다시_확인한다() {
        EventPublication revived = repository.save(row(WITHDRAWN, row -> {}));

        Integer deleted =
                new TransactionTemplate(transactionManager)
                        .execute(tx -> repository.deleteFinished(List.of(revived.getId())));

        assertThat(deleted).isZero();
        assertThat(repository.findById(revived.getId())).isPresent();
    }

    // T3
    @Test
    void 천_줄이_넘어도_탈퇴_회원의_줄만_지운다() {
        List<EventPublication> rows = new ArrayList<>();
        for (int i = 0; i < 2 * MemberEventPublications.BATCH_SIZE + 2; i++) {
            rows.add(row(i % 2 == 0 ? WITHDRAWN : OTHER, MemberEventPublicationsTest::processed));
        }
        repository.saveAll(rows);

        int deleted = publications.erase(List.of(WITHDRAWN, 999L));

        assertThat(deleted).isEqualTo(MemberEventPublications.BATCH_SIZE + 1);
        assertThat(repository.findAll())
                .hasSize(MemberEventPublications.BATCH_SIZE + 1)
                .allSatisfy(row -> assertThat(row.getPayload()).contains("" + OTHER));
    }

    @Test
    void 대상이_없으면_아무것도_지우지_않는다() {
        repository.save(row(OTHER, MemberEventPublicationsTest::processed));

        assertThat(publications.erase(List.of())).isZero();
        assertThat(repository.count()).isEqualTo(1);
    }

    // T5: 이 칸이 없는 이벤트는 탈퇴해도 지워지지 않는다
    @Test
    void 모든_내구_이벤트는_회원_번호를_memberId에_담는다() {
        Map<?, ?> byEventType = (Map<?, ?>) ReflectionTestUtils.getField(registry, "byEventType");

        assertThat(byEventType).isNotEmpty();
        assertThat(byEventType.keySet())
                .allSatisfy(
                        type ->
                                assertThat(
                                                Stream.of(((Class<?>) type).getRecordComponents())
                                                        .filter(
                                                                field ->
                                                                        field.getType()
                                                                                        == long
                                                                                                .class
                                                                                || field.getType()
                                                                                        == Long
                                                                                                .class)
                                                        .map(RecordComponent::getName))
                                        .as("%s", type)
                                        .contains(MemberEventPublications.MEMBER_ID));
    }
}
