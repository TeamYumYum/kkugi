package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberNotification;
import com.ssafy.kkugi.domain.member.model.MemberNotificationRepository;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 받은 알림 한 건을 새 트랜잭션에서 쓴다(S15P31E101-603, S15P31E101-801). 기존 덮어쓰기와 최초 저장 모두 같은 회원 잠금을 사용한다. */
@Service
@RequiredArgsConstructor
class MemberNotificationWriter {

    private final MemberRepository memberRepository;
    private final MemberNotificationRepository notificationRepository;
    private final MemberClock clock;

    /**
     * 같은 키가 있으면 덮어쓰고 없으면 만든다. 회원을 쓰기 잠금으로 읽어 탈퇴와 차례로 실행한다. 그래서 탈퇴한 회원의 알림이 남지 않는다.
     *
     * @return 저장했으면 true. 회원이 없거나 탈퇴했으면 false
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean upsert(
            Long memberId, String key, String title, String body, Map<String, String> data) {
        return write(memberId, key, title, body, data, true);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insertIfAbsent(
            Long memberId, String key, String title, String body, Map<String, String> data) {
        write(memberId, key, title, body, data, false);
    }

    private boolean write(
            Long memberId,
            String key,
            String title,
            String body,
            Map<String, String> data,
            boolean refreshExisting) {
        Optional<Member> member = memberRepository.findByIdForUpdate(memberId);
        if (member.isEmpty() || member.get().isWithdrawn()) {
            return false;
        }
        Optional<MemberNotification> existing =
                notificationRepository.findByMemberIdAndNotificationKey(memberId, key);
        if (existing.isPresent()) {
            if (refreshExisting) {
                existing.get().resend(title, body, data, clock.now());
            }
            return true;
        }
        // 같은 키의 동시 저장은 유일 제약이 막는다. 여기서 플러시해 그 위반을 이 트랜잭션 안에서 드러낸다
        notificationRepository.saveAndFlush(
                MemberNotification.sent(memberId, key, title, body, data, clock.now()));
        return true;
    }
}
