package com.ssafy.kkugi.domain.member.model;

import static com.ssafy.kkugi.domain.member.model.BodyInfoTest.body;
import static com.ssafy.kkugi.domain.member.model.MemberTest.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

// 플랜 T22·T23. 회원 묶음(회원, 소셜 계정, 프로필)의 매핑을 H2(MySQL 호환 모드)에서 확인한다. MySQL 마이그레이션은 compose MySQL에서 따로
// 확인한다.
@SpringBootTest
@Transactional
class MemberRepositoryTest {

    @Autowired private MemberRepository memberRepository;
    @Autowired private EntityManager entityManager;

    // T22
    @Test
    void onboardedProfileIsSavedWithMember() {
        Member member = Member.register(SocialProvider.KAKAO, "repo-profile", null);
        member.completeOnboarding(Nickname.of("꾸기"), body("175.555", "70"), HealthGoal.GAIN, NOW);
        Long id = memberRepository.saveAndFlush(member).getId();
        entityManager.clear();

        Member found = memberRepository.findById(id).orElseThrow();

        assertThat(found.isOnboarded()).isTrue();
        assertThat(found.getNickname()).isEqualTo(Nickname.of("꾸기"));
        assertThat(found.getProfile().getBodyInfo()).isEqualTo(body("175.56", "70"));
        assertThat(found.getProfile().getHealthGoal()).isEqualTo(HealthGoal.GAIN);
        assertThat(found.getProfile().getCreatedAt()).isNotNull();
    }

    // S15P31E101-336 플랜 T10. 바꾼 그림이 저장되고 다시 읽힌다. 테스트 DB는 entity로 스키마를 만들므로 Flyway 파일은 검증하지 않는다
    @Test
    void changedAvatarIsSavedAndRead() {
        Member member = Member.register(SocialProvider.KAKAO, "repo-avatar", null);
        member.completeOnboarding(Nickname.of("꾸기"), body("175", "70"), HealthGoal.LOSE, NOW);
        Long id = memberRepository.saveAndFlush(member).getId();
        entityManager.clear();

        memberRepository.findById(id).orElseThrow().changeAvatar(ProfileAvatar.WINK);
        entityManager.flush();
        entityManager.clear();

        assertThat(memberRepository.findById(id).orElseThrow().getProfile().getAvatar())
                .isEqualTo(ProfileAvatar.WINK);
    }

    // T22. 온보딩 전 회원은 닉네임과 프로필이 없다
    @Test
    void registeredMemberHasNoProfile() {
        Long id =
                memberRepository
                        .saveAndFlush(Member.register(SocialProvider.KAKAO, "repo-new", null))
                        .getId();
        entityManager.clear();

        Member found = memberRepository.findById(id).orElseThrow();

        assertThat(found.isOnboarded()).isFalse();
        assertThat(found.getNickname()).isNull();
        assertThat(found.getProfile()).isNull();
    }

    // T22. 저장된 회원을 다시 읽어 온보딩하고(-33의 경로), 다시 읽어 고친다(-34의 경로)
    @Test
    void savedMemberCanBeOnboardedThenUpdated() {
        Long id =
                memberRepository
                        .saveAndFlush(Member.register(SocialProvider.KAKAO, "repo-reload", null))
                        .getId();
        entityManager.clear();

        memberRepository
                .findById(id)
                .orElseThrow()
                .completeOnboarding(Nickname.of("꾸기"), body("175.5", "70"), HealthGoal.LOSE, NOW);
        entityManager.flush();
        entityManager.clear();
        boolean changed =
                memberRepository
                        .findById(id)
                        .orElseThrow()
                        .updateProfile(Nickname.of("새꾸기"), body("180", "70"), HealthGoal.GAIN);
        entityManager.flush();
        entityManager.clear();

        Member found = memberRepository.findById(id).orElseThrow();
        assertThat(changed).isTrue();
        assertThat(found.getOnboardedAt()).isEqualTo(NOW);
        assertThat(found.getNickname()).isEqualTo(Nickname.of("새꾸기"));
        assertThat(found.getProfile().getBodyInfo()).isEqualTo(body("180", "70"));
        assertThat(found.getProfile().getHealthGoal()).isEqualTo(HealthGoal.GAIN);
    }

    // T23
    @Test
    void findsMemberBySocialIdentityAndSavesAccountWithMember() {
        Member saved =
                memberRepository.saveAndFlush(
                        Member.register(SocialProvider.KAKAO, "repo-social", "a@b.c"));
        entityManager.clear();

        assertThat(memberRepository.findBySocialIdentity(SocialProvider.KAKAO, "repo-social"))
                .map(Member::getId)
                .contains(saved.getId());
        assertThat(memberRepository.findBySocialIdentity(SocialProvider.GOOGLE, "repo-social"))
                .isEmpty();
        Long accounts =
                entityManager
                        .createQuery(
                                "select count(s) from SocialAccount s where s.member.id = :id",
                                Long.class)
                        .setParameter("id", saved.getId())
                        .getSingleResult();
        assertThat(accounts).isEqualTo(1L);
    }
}
