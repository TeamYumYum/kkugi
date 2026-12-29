package com.ssafy.kkugi.global.event;

import com.ssafy.kkugi.global.event.EventPublicationRepository.FinishedPayload;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * 탈퇴한 회원의 발행 기록을 지운다(REQ-NF-09, ADR-0035). 이벤트 본문에 회원 번호와 식사·운동·결제 내용이 있어, 처리된 줄의 7일 보관을 기다리지 않는다.
 *
 * <p>처리된 줄과 멈춘 줄만 지운다. 아직 전달할 줄은 남기고, 처리되거나 멈춘 뒤의 다음 실행이 지운다.
 *
 * <p>회원 번호는 열이 아니라 본문에 있다. 그래서 {@value #BATCH_SIZE}줄씩 읽어 본문의 {@code memberId}로 고른다. 모든 내구 이벤트가 이 칸을
 * 갖는지는 테스트가 확인한다. 한 묶음마다 따로 커밋해 발행과 릴레이를 오래 막지 않는다.
 */
@Component
public class MemberEventPublications {

    static final int BATCH_SIZE = 1_000;
    static final String MEMBER_ID = "memberId";

    private final EventPublicationRepository repository;
    private final TransactionOperations transactions;
    private final JsonMapper payloads = JsonMapper.builder().build();

    MemberEventPublications(
            EventPublicationRepository repository, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** 이 회원들의 처리된 줄과 멈춘 줄을 모두 지우고, 지운 줄 수를 돌려준다. */
    public int erase(Collection<Long> memberIds) {
        if (memberIds.isEmpty()) {
            return 0;
        }
        Set<Long> targets = Set.copyOf(memberIds);
        int total = 0;
        long after = 0;
        while (true) {
            List<FinishedPayload> page =
                    repository.findFinishedAfter(after, PageRequest.of(0, BATCH_SIZE));
            List<Long> ids =
                    page.stream()
                            .filter(row -> targets.contains(memberIdOf(row)))
                            .map(FinishedPayload::getId)
                            .toList();
            if (!ids.isEmpty()) {
                total += transactions.execute(status -> repository.deleteFinished(ids));
            }
            if (page.size() < BATCH_SIZE) {
                return total;
            }
            after = page.getLast().getId();
        }
    }

    private long memberIdOf(FinishedPayload row) {
        return payloads.readTree(row.getPayload()).path(MEMBER_ID).asLong(0);
    }
}
