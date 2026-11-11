package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.Badge;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 성장 조회 유스케이스. 트랜잭션 경계를 이 클래스가 코드로 연다(S15P31E101-638).
 *
 * <p>대부분의 요청은 줄 뱃지가 없다. 그러면 지급 확인과 요약 조회를 읽기 전용·REPEATABLE_READ 트랜잭션 하나에서 끝낸다. 안에서 부르는 읽기가 모두 이
 * 트랜잭션에 참여하므로 커넥션 하나로 끝난다. 예전에는 둘이 각자 짧은 트랜잭션을 열어 한 요청이 커넥션을 여러 번 빌렸고, 요청이 몰리면 빌릴 때마다 풀을 다시 기다렸다.
 *
 * <p>줄 뱃지가 있을 때만 읽기 트랜잭션을 닫은 뒤 {@link BadgeAwarder}로 지급하고, 요약을 다시 읽는다. 지급 중의 유일 제약 경합 예외가 읽기 트랜잭션을
 * 롤백 전용으로 만들지 않게 하기 위해서다. 읽기 트랜잭션 안에서 지급하면 바깥 연결을 쥔 채 지급용 연결을 또 기다리게 된다(S15P31E101-454 결함 1). 다시 읽은
 * 요약에는 방금 준 뱃지의 획득 시각이 담긴다.
 *
 * <p>읽기 단계를 별도 빈의 {@code @Transactional} 메서드로 떼지 않고 {@link TransactionTemplate}으로 연다. 유스케이스가 하위 부품을
 * 부르는 한 방향 의존을 지키기 위해서다.
 *
 * <p>지급 경로 자체는 이 변경 전과 같다. 그래서 알림 발송이 켜져 있으면 지급 중에 알림이 기기 토큰을 새 트랜잭션으로 읽어 잠깐 연결 둘을 쥔다 ({@code
 * FcmNotifier}, S15P31E101-570). 지급은 드물어 이번 범위에서 다루지 않는다.
 */
@Service
public class GrowthSummaryService {

    private final BadgeAwarder badgeAwarder;
    private final GrowthQueryService growthQueryService;
    private final TransactionOperations readTx;

    public GrowthSummaryService(
            BadgeAwarder badgeAwarder,
            GrowthQueryService growthQueryService,
            PlatformTransactionManager transactionManager) {
        this.badgeAwarder = badgeAwarder;
        this.growthQueryService = growthQueryService;
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setReadOnly(true);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.readTx = template;
    }

    public GrowthSummary summary(Long memberId) {
        Read read = readTx.execute(status -> read(memberId));
        if (!read.needsAward()) {
            return read.summary();
        }
        badgeAwarder.award(memberId, read.eligible());
        return growthQueryService.summary(memberId);
    }

    /** 읽기 트랜잭션 안에서 부른다. 줄 뱃지가 없으면 요약을, 있으면 줄 뱃지 목록만 돌려준다. */
    private Read read(Long memberId) {
        List<Badge> eligible = badgeAwarder.eligible(memberId);
        if (!eligible.isEmpty()) {
            return new Read(null, eligible);
        }
        return new Read(growthQueryService.summary(memberId), List.of());
    }

    /** 읽기 단계의 결과. 요약과 줄 뱃지 중 하나만 있다. */
    private record Read(GrowthSummary summary, List<Badge> eligible) {

        boolean needsAward() {
            return summary == null;
        }
    }
}
