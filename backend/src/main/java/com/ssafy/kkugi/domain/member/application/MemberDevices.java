package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.MemberDeviceRepository;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 알림을 받을 기기의 공개 조회와 정리(REQ-MEMBER-12, 모델 문서 2.2, 컨텍스트 맵 Member → infrastructure/fcm). {@code
 * infrastructure/fcm}이 발송할 토큰을 읽고, FCM이 거절한 토큰을 버린다. 기기는 Member 것이므로 Member 상태는 이 서비스만 바꾼다.
 */
@Service
@RequiredArgsConstructor
public class MemberDevices {

    private final MemberDeviceRepository memberDeviceRepository;

    /** 그 회원이 등록한 기기의 FCM 토큰. 기기가 없으면 빈 목록이다. */
    @Transactional(readOnly = true)
    public List<String> tokensOf(Long memberId) {
        return memberDeviceRepository.findFcmTokensByMemberId(memberId);
    }

    /**
     * FCM이 거절한 토큰({@code UNREGISTERED}, {@code SENDER_ID_MISMATCH}, S15P31E101-362 플랜 U3)의 기기를 지운다.
     * 모르는 토큰은 건너뛴다.
     */
    @Transactional
    public void discardRejected(Collection<String> fcmTokens) {
        if (fcmTokens == null || fcmTokens.isEmpty()) {
            return;
        }
        memberDeviceRepository.deleteAllByFcmTokenIn(fcmTokens);
    }
}
