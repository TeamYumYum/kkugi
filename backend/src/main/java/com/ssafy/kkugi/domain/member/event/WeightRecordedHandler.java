package com.ssafy.kkugi.domain.member.event;

import com.ssafy.kkugi.domain.coaching.event.WeightRecorded;
import com.ssafy.kkugi.domain.member.application.MemberProfileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Coaching의 체중 기록을 프로필 몸무게에 반영한다(S15P31E101-230, ADR-0008). 기록이 커밋된 뒤에만 받고, 가장 최근 날짜 기록일 때만 반영한다.
 * 지난 날짜를 고친 기록은 프로필을 바꾸지 않는다. 같은 이벤트가 다시 와도 같은 값이라 결과가 같다.
 *
 * <p>Member는 Coaching의 이벤트 record만 본다. Member application이 Coaching application을 부르면 두 컨텍스트가 순환하므로
 * 그렇게 하지 않는다(컨텍스트 맵 6장).
 *
 * <p>반영에 실패하면 회원 ID·날짜와 함께 오류 로그를 남기고 다시 던지지 않는다. 체중 기록은 이미 커밋되었으므로 프로필 몸무게는 다음 가장 최근 날짜 기록 때까지 옛
 * 값으로 남는다(플랜 D5, Growth 핸들러와 같은 한계).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeightRecordedHandler {

    private final MemberProfileService profileService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(WeightRecorded event) {
        if (!event.latest()) {
            return;
        }
        try {
            profileService.syncWeight(event.memberId(), event.weightKg());
        } catch (RuntimeException e) {
            log.error(
                    "체중 기록을 프로필 몸무게에 반영하지 못했다. memberId={}, recordedOn={}",
                    event.memberId(),
                    event.recordedOn(),
                    e);
        }
    }
}
