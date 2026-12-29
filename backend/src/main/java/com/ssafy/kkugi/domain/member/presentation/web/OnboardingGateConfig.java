package com.ssafy.kkugi.domain.member.presentation.web;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.handler.MappedInterceptor;

/**
 * 온보딩 전 회원 차단을 모든 API에 건다. 로그인·재발급·로그아웃과 온보딩 자신, 탈퇴, 관리자 API만 뺀다(docs/design/auth.md 4장). 온보딩 전 회원도
 * 탈퇴할 수 있어야 하므로 탈퇴를 뺀다(REQ-MEMBER-10). 관리자 API는 보안 필터가 ADMIN만 통과시키므로 이 경로를 빼면 관리자만 면제된다. 관리자는 신체
 * 정보를 넣는 온보딩을 하지 않는다 (S15P31E101-266). 검사는 회원 상태를 아는 Member가 맡고 {@code global}에 두지 않는다. 공통 코드가 도메인을
 * 알면 의존 방향이 거꾸로 되기 때문이다.
 *
 * <p>{@code WebMvcConfigurer} 대신 {@link MappedInterceptor} 빈으로 등록한다. {@code @WebMvcTest} 슬라이스는
 * {@code WebMvcConfigurer}를 불러오지만 이 설정은 불러오지 않아, Member 서비스가 없는 슬라이스 테스트가 깨지지 않는다.
 */
@Configuration
public class OnboardingGateConfig {

    static final String[] EXCLUDED_PATHS = {
        "/api/v1/auth/**",
        "/api/v1/members/me/onboarding",
        "/api/v1/members/me",
        "/api/v1/admin/**",
        // 결제사가 부른다. 회원이 없는 요청이다(ADR-0038)
        "/api/v1/payments/webhooks/**"
    };

    @Bean
    MappedInterceptor onboardingGate(MemberOnboardingStatus onboardingStatus) {
        return new MappedInterceptor(
                new String[] {"/api/v1/**", "/api/v2/coaching/chat/stream"},
                EXCLUDED_PATHS,
                new OnboardingGateInterceptor(onboardingStatus, true));
    }

    /**
     * 관리자 API는 온보딩 검사에서 빠지지만 탈퇴 회원은 막는다. 탈퇴한 관리자의 다른 기기에 남은 토큰으로 검수 결과를 쓰지 못하게 하기
     * 위해서다(S15P31E101-282 리뷰 U3). 역할 검사는 보안 필터가 먼저 한다.
     */
    @Bean
    MappedInterceptor withdrawnAdminGate(MemberOnboardingStatus onboardingStatus) {
        return new MappedInterceptor(
                new String[] {"/api/v1/admin/**"},
                new OnboardingGateInterceptor(onboardingStatus, false));
    }
}
