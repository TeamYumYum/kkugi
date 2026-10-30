package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.MemberDeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 폰의 알림 기기 등록과 해제(REQ-MEMBER-12, 모델 문서 2.2). 등록은 같은 요청을 다시 보내도 결과가 같고, 해제는 자기 기기만 지운다. 기기 API는 온보딩
 * 게이트 안에 있어 온보딩을 마친 회원만 부른다(플랜 S15P31E101-361 D10).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberDeviceService {

    private final MemberDeviceRegistrar memberDeviceRegistrar;
    private final MemberDeviceRepository memberDeviceRepository;

    /**
     * 같은 설치 ID나 토큰의 첫 등록이 동시에 오면 한쪽은 유일 제약에 걸린다. 읽은 기기를 다른 요청이 먼저 지우거나 바꾸면 동시성 실패가 난다(리뷰 U3). 두 경우
     * 모두 한 번 다시 등록한다. 다시 등록하면 상대가 커밋한 행을 읽고 덮어쓰므로 결과가 같다. 두 번째도 실패하면 그대로 던진다.
     */
    public void register(Long memberId, String installId, String fcmToken) {
        try {
            memberDeviceRegistrar.register(memberId, installId, fcmToken);
        } catch (DataIntegrityViolationException | ConcurrencyFailureException e) {
            log.info("동시 등록 경합으로 기기 등록이 거부되어 다시 등록한다. memberId={}", memberId, e);
            memberDeviceRegistrar.register(memberId, installId, fcmToken);
        }
    }

    /** 없거나 남의 기기면 아무것도 바꾸지 않고 끝난다. */
    @Transactional
    public void unregister(Long memberId, String installId) {
        memberDeviceRepository.deleteOwned(memberId, installId);
    }
}
