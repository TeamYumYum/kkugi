package com.ssafy.kkugi.domain.growth.event;

import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.growth.application.GrowthToday;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.global.config.AsyncEventConfig;
import com.ssafy.kkugi.global.event.EventRetry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 회원이 온보딩을 마치면 꾸기를 시작한다(REQ-GROWTH-01, ADR-0008). 온보딩이 커밋된 뒤에만 받으므로 롤백된 온보딩에서는 시작하지 않는다.
 *
 * <p>이벤트 전용 실행기에서 비동기로 처리한다(S15P31E101-156). 요청 스레드에서 돌면 온보딩의 연결을 쥔 채 두 번째 연결을 기다려, 동시 온보딩이 연결 풀을
 * 채우면 실패한다. {@link GrowthService}가 새 트랜잭션으로 저장하며, 같은 이벤트가 두 번 와도 성장 기록은 하나다(모델 문서 규칙 1). 시작일은 이벤트에
 * 시각이 없어 처리하는 시점의 한국 시간 날짜로 정한다. 대기열이 비어 있으면 온보딩한 날과 같고, 자정 직전에 대기열이 밀리면 하루 늦어질 수 있다(알려진 한계, 플랜
 * S15P31E101-156 설계 결정 9).
 *
 * <p>교착처럼 빨리 끝나는 잠금 실패는 {@link EventRetry}로 다시 시도한다(잠금 대기 시간 초과는 제외). 그래도 실패하면 회원 ID와 함께 오류 로그를 남기고
 * 다시 던지지 않는다. 온보딩은 이미 커밋되어 되돌릴 수 없고, 그 회원의 판정 결과는 성장 기록 없이도 보관된다(규칙 13).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemberOnboardedHandler {

    private final GrowthService growthService;
    private final GrowthToday today;
    private final EventRetry retry;

    @Async(AsyncEventConfig.EVENT_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(MemberOnboarded event) {
        try {
            retry.run(
                    "MemberOnboardedHandler",
                    () -> growthService.start(event.memberId(), today.get()));
        } catch (RuntimeException e) {
            log.error(
                    "온보딩 뒤 성장 시작에 실패했다. 판정 결과는 보관되지만 성장 기록이 없다. memberId={}", event.memberId(), e);
        }
    }
}
