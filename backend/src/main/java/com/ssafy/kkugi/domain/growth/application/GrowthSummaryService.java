package com.ssafy.kkugi.domain.growth.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 성장 조회 유스케이스. 트랜잭션 경계를 이 클래스가 코드로 연다(S15P31E101-638).
 *
 * <p>요약 조회를 읽기 전용·REPEATABLE_READ 트랜잭션 하나에서 끝낸다. 안에서 부르는 읽기가 모두 이 트랜잭션에 참여하므로 커넥션 하나로 끝난다. 예전에는
 * 읽기마다 짧은 트랜잭션을 열어 한 요청이 커넥션을 여러 번 빌렸고, 요청이 몰리면 빌릴 때마다 풀을 다시 기다렸다.
 *
 * <p>성장 조회는 뱃지를 지급하지 않는다. 지급은 기록이 저장된 뒤 Growth 이벤트 핸들러가 맡는다(S15P31E101-790).
 *
 * <p>읽기 트랜잭션을 별도 빈의 {@code @Transactional} 메서드로 떼지 않고 {@link TransactionTemplate}으로 연다. 유스케이스가 하위
 * 부품을 부르는 한 방향 의존을 지키기 위해서다.
 */
@Service
public class GrowthSummaryService {

    private final GrowthQueryService growthQueryService;
    private final TransactionOperations readTx;

    public GrowthSummaryService(
            GrowthQueryService growthQueryService, PlatformTransactionManager transactionManager) {
        this.growthQueryService = growthQueryService;
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setReadOnly(true);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.readTx = template;
    }

    public GrowthSummary summary(Long memberId) {
        return readTx.execute(status -> growthQueryService.summary(memberId));
    }
}
