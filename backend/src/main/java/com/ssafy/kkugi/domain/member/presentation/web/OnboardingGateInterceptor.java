package com.ssafy.kkugi.domain.member.presentation.web;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 온보딩 전 회원과 탈퇴 회원 차단(REQ-MEMBER-07·10, 모델 문서 4장). 인증된 회원의 요청마다 DB에서 온보딩 여부를 확인하고, 탈퇴한 회원이면 401
 * {@code MEMBER_WITHDRAWN}, 온보딩 전이거나 회원 행이 없으면 403 {@code MEMBER_NOT_ONBOARDED}다. 탈퇴 뒤 다른 기기에 남은
 * 액세스 토큰이 데이터를 새로 쓰지 못하게 하는 것도 이 검사다. 토큰이 없는 요청은 보안 필터가 먼저 401로 막는다. 적용 경로와 등록은 {@link
 * OnboardingGateConfig}가 맡는다.
 */
@RequiredArgsConstructor
public class OnboardingGateInterceptor implements HandlerInterceptor {

    private final MemberOnboardingStatus onboardingStatus;

    /** 거짓이면 탈퇴 회원만 막는다. 온보딩 없이 부르는 관리자 API에 쓴다(S15P31E101-282 리뷰 U3). */
    private final boolean onboardingRequired;

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.getPrincipal() instanceof AuthenticatedMember member
                && (!onboardingRequired || !onboardingStatus.isOnboarded(member.memberId()))) {
            if (onboardingStatus.isWithdrawn(member.memberId())) {
                throw new BusinessException(ErrorCode.MEMBER_WITHDRAWN);
            }
            if (onboardingRequired) {
                throw new BusinessException(ErrorCode.MEMBER_NOT_ONBOARDED);
            }
        }
        return true;
    }
}
