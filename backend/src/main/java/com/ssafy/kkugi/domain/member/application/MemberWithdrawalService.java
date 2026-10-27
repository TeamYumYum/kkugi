package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.global.security.jwt.AuthTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 탈퇴 유스케이스(REQ-MEMBER-10). DB 쓰기는 {@link MemberWithdrawer}의 짧은 트랜잭션에서 하고, 커밋된 뒤에 그 회원의 리프레시 토큰을 모두
 * 지운다. Redis 호출이 DB 커넥션을 붙들지 않고, 롤백된 탈퇴가 로그아웃만 남기지 않게 하기 위해서다. 이 클래스는 트랜잭션을 열지 않는다.
 *
 * <p>이미 발급한 액세스 토큰은 만료까지 유효하지만 온보딩 게이트가 탈퇴 회원을 {@code MEMBER_WITHDRAWN}으로 막는다(플랜 S15P31E101-282
 * D7). 이미 탈퇴한 회원이 다시 불러도 성공으로 끝나 폰의 재시도가 안전하다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberWithdrawalService {

    private final MemberWithdrawer memberWithdrawer;
    private final AuthTokenService authTokenService;

    public void withdraw(long memberId) {
        memberWithdrawer.withdraw(memberId);
        try {
            authTokenService.logout(memberId);
        } catch (RuntimeException e) {
            // 탈퇴는 이미 커밋됐다. 남은 리프레시 토큰으로 재발급해도 게이트가 막으므로 실패로 돌려주지 않는다
            log.error("탈퇴 뒤 리프레시 토큰 삭제에 실패했다. memberId={}", memberId, e);
        }
    }
}
