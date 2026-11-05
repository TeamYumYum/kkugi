package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.growth.model.MemberBadge;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 지급의 읽기와 쓰기를 각각 짧은 트랜잭션으로 연다.
 *
 * <p>바깥에 트랜잭션이 없는 자리에서 부르므로 한 번에 연결 하나만 쥔다. 경합으로 취소된 지급이 다른 지급까지 취소하지도 않는다.
 */
@Service
@RequiredArgsConstructor
public class BadgeAwardStore {
    private final BadgeRepository badges;
    private final MemberBadgeRepository earned;
    private final MemberOnboardingStatus memberStatus;

    @Transactional(readOnly = true)
    public List<Badge> pending(Long memberId) {
        return badges.findUnawardedFirstRecords(memberId);
    }

    /** 탈퇴가 먼저 커밋되면 지급하지 않는다. 지우고 난 뒤에 획득 행을 다시 만들지 않기 위해서다(리뷰 R2 F3). */
    @Transactional
    public void award(Long memberId, Badge badge, LocalDateTime earnedAt) {
        if (memberStatus.isWithdrawn(memberId)) {
            return;
        }
        earned.saveAndFlush(MemberBadge.awardFirstRecord(memberId, badge, earnedAt));
    }

    /** 실패한 트랜잭션의 조회 결과 대신 새로 커밋된 획득 사실을 확인해야 한다. */
    @Transactional(readOnly = true)
    public boolean exists(Long memberId, Long badgeId) {
        return earned.existsByMemberIdAndBadgeId(memberId, badgeId);
    }
}
