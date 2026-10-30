package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberDevice;
import com.ssafy.kkugi.domain.member.model.MemberDeviceRepository;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 알림 기기 등록의 DB 쓰기(REQ-MEMBER-12, 플랜 S15P31E101-361 D5·D6). 같은 토큰이 다른 설치 ID의 기기에 있으면 그 기기를 먼저 지운 뒤,
 * 같은 설치 ID의 기기를 덮어쓰거나 새로 만든다. 즉시 flush하므로 같은 설치 ID나 토큰의 첫 등록이 동시에 와서 유일 제약에 걸리거나, 읽은 기기를 다른 요청이 먼저
 * 지우거나 바꾸면 예외가 호출자에게 돌아가고 이 트랜잭션은 통째로 롤백된다. 호출자는 트랜잭션 밖이라 다시 시도하면 상대가 커밋한 행을 읽는다({@link
 * MemberAuthService}의 가입 경합과 같은 방식).
 *
 * <p>회원을 쓰기 잠금으로 먼저 읽는다. 탈퇴({@link MemberWithdrawer})도 같은 잠금을 쓰므로 등록과 탈퇴는 차례로 실행되고, 탈퇴한 회원의 기기가 남지
 * 않는다(리뷰 U2). 온보딩 게이트는 요청을 시작할 때 한 번만 확인하므로 이 경합을 막지 못한다.
 */
@Service
@RequiredArgsConstructor
public class MemberDeviceRegistrar {

    private final MemberRepository memberRepository;
    private final MemberDeviceRepository memberDeviceRepository;

    @Transactional
    public void register(Long memberId, String installId, String fcmToken) {
        Member member =
                memberRepository
                        .findByIdForUpdate(memberId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "회원을 찾을 수 없다"));
        if (member.isWithdrawn()) {
            throw new BusinessException(ErrorCode.MEMBER_WITHDRAWN);
        }
        memberDeviceRepository.deleteByFcmTokenOnOtherInstall(fcmToken, installId);
        MemberDevice device =
                memberDeviceRepository
                        .findByInstallId(installId)
                        .map(
                                existing -> {
                                    existing.reassign(memberId, fcmToken);
                                    return existing;
                                })
                        .orElseGet(() -> MemberDevice.register(memberId, installId, fcmToken));
        memberDeviceRepository.saveAndFlush(device);
    }
}
