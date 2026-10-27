package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

// 플랜 S15P31E101-290 T1. 실제 H2에 회원을 저장하고 고정한 지금을 기준으로 정리 창을 확인한다. 지금을 먼 미래로 두어 다른 테스트가 남긴 탈퇴 회원이
// 창에 들어오지 않게 한다.
@SpringBootTest
class WithdrawnMembersTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime NOW = LocalDateTime.of(2099, 1, 10, 4, 0);

    @Autowired private MemberRepository memberRepository;

    private final List<Long> saved = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        memberRepository.deleteAllById(saved);
    }

    // T1
    @Test
    void 정리_창_안에_탈퇴한_회원_ID만_돌려준다() {
        Long a = withdrawn(NOW.minusDays(1));
        Long b = withdrawn(NOW.minusDays(7).plusHours(1));
        withdrawn(NOW.minusDays(7).minusHours(1));
        // 탈퇴하지 않은 회원. 온보딩 여부와 관계없이 활동 상태라 대상이 아니다
        active();
        WithdrawnMembers withdrawnMembers =
                new WithdrawnMembers(
                        memberRepository,
                        new MemberClock(Clock.fixed(NOW.atZone(SEOUL).toInstant(), SEOUL)));

        assertThat(withdrawnMembers.idsInCleanupWindow()).containsExactly(a, b);
    }

    private Long withdrawn(LocalDateTime at) {
        Member member = register();
        member.withdraw(at);
        Long id = memberRepository.save(member).getId();
        saved.add(id);
        return id;
    }

    private void active() {
        saved.add(memberRepository.save(register()).getId());
    }

    private static Member register() {
        return Member.register(SocialProvider.EMAIL_DEV, "withdrawn-" + UUID.randomUUID(), null);
    }
}
