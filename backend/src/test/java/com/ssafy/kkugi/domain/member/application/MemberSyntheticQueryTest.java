package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

// 다른 컨텍스트에 내보내는 인공 회원 여부(S15P31E101-791).
@SpringBootTest
@Transactional
class MemberSyntheticQueryTest {
    @Autowired private MemberSyntheticQueryService service;
    @Autowired private MemberRepository members;

    // T1
    @Test
    void matchesSyntheticEmail() {
        assertThat(
                        service.isSynthetic(
                                save(SocialProvider.EMAIL_DEV, "lt-00001@synthetic.kkugi.test")))
                .isTrue();
    }

    // T2
    @Test
    void ignoresDomainCase() {
        assertThat(
                        service.isSynthetic(
                                save(SocialProvider.EMAIL_DEV, "LT-00002@SYNTHETIC.KKUGI.TEST")))
                .isTrue();
    }

    // T3
    @Test
    void excludesSocialProviders() {
        assertThat(service.isSynthetic(save(SocialProvider.KAKAO, "social@example.com"))).isFalse();
        assertThat(service.isSynthetic(save(SocialProvider.GOOGLE, "social@example.com")))
                .isFalse();
    }

    // T4
    @Test
    void excludesOtherDevDomain() {
        assertThat(service.isSynthetic(save(SocialProvider.EMAIL_DEV, "team@example.com")))
                .isFalse();
        assertThat(
                        service.isSynthetic(
                                save(SocialProvider.EMAIL_DEV, "team@dev.synthetic.kkugi.test")))
                .isFalse();
    }

    // T5
    @Test
    void excludesReviewProvider() {
        assertThat(service.isSynthetic(save(SocialProvider.REVIEW, "review@synthetic.kkugi.test")))
                .isFalse();
    }

    // T6
    @Test
    void excludesKakaoWithSyntheticDomain() {
        assertThat(service.isSynthetic(save(SocialProvider.KAKAO, "social@synthetic.kkugi.test")))
                .isFalse();
    }

    // T7
    @Test
    void excludesMissingMember() {
        assertThat(service.isSynthetic(Long.MAX_VALUE)).isFalse();
    }

    private long save(SocialProvider provider, String email) {
        return members.saveAndFlush(Member.register(provider, UUID.randomUUID().toString(), email))
                .getId();
    }
}
