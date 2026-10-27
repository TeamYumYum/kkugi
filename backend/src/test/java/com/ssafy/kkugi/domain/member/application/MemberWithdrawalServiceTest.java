package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.jwt.AuthTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// S15P31E101-282 플랜 T9·T10. 리프레시 토큰 삭제는 탈퇴가 커밋된 뒤에만 하고, 그 실패는 탈퇴 결과를 바꾸지 않는다.
class MemberWithdrawalServiceTest {

    private static final long MEMBER_ID = 7L;

    private MemberWithdrawer withdrawer;
    private AuthTokenService authTokenService;
    private MemberWithdrawalService service;

    @BeforeEach
    void setUp() {
        withdrawer = mock(MemberWithdrawer.class);
        authTokenService = mock(AuthTokenService.class);
        service = new MemberWithdrawalService(withdrawer, authTokenService);
    }

    @Test
    void 트랜잭션이_실패하면_토큰을_지우지_않는다() {
        given(withdrawer.withdraw(MEMBER_ID))
                .willThrow(new BusinessException(ErrorCode.NOT_FOUND, "회원을 찾을 수 없다"));

        assertThatThrownBy(() -> service.withdraw(MEMBER_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.NOT_FOUND);
        verify(authTokenService, never()).logout(anyLong());
    }

    @Test
    void 토큰_삭제가_실패해도_탈퇴는_성공한다() {
        given(withdrawer.withdraw(MEMBER_ID)).willReturn(true);
        willThrow(new IllegalStateException("redis down"))
                .given(authTokenService)
                .logout(MEMBER_ID);

        assertThatCode(() -> service.withdraw(MEMBER_ID)).doesNotThrowAnyException();
        verify(authTokenService).logout(MEMBER_ID);
    }
}
