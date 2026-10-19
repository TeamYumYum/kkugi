package com.ssafy.kkugi.domain.member.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.global.security.MemberRole;
import org.junit.jupiter.api.Test;

// 플랜 T28. 가입 규칙은 엔티티가 지킨다(ADR-0016).
class MemberTest {

    @Test
    void registerStartsAsActiveUserNotOnboarded() {
        Member member = Member.register();

        assertThat(member.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(member.getRole()).isEqualTo(MemberRole.USER);
        assertThat(member.getOnboardedAt()).isNull();
        assertThat(member.isOnboarded()).isFalse();
        assertThat(member.getNickname()).isNull();
    }

    @Test
    void socialProviderLoginPathMapsOnlySocialProviders() {
        assertThat(SocialProvider.fromLoginPath("kakao")).contains(SocialProvider.KAKAO);
        assertThat(SocialProvider.fromLoginPath("google")).contains(SocialProvider.GOOGLE);
        assertThat(SocialProvider.fromLoginPath("dev")).isEmpty();
        assertThat(SocialProvider.fromLoginPath("KAKAO")).isEmpty();
    }
}
