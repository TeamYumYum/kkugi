package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 지급에 필요한 읽기를 짧은 트랜잭션으로 연다.
 *
 * <p>바깥에 트랜잭션이 있으면 그 트랜잭션에 참여하고, 없으면 짧은 트랜잭션을 연다. 지금의 지급 경로(저장 직후 첫 기록 지급, 기록 이벤트 핸들러, 서버 시작 처리)는
 * 모두 바깥 트랜잭션 없이 부른다(S15P31E101-790). 어느 경우에도 새 트랜잭션을 따로 열지 않으므로 한 번에 연결 하나만 쥔다. 미지급 조회에는 회원별 쓰기 잠금이
 * 필요하지 않다.
 */
@Service
@RequiredArgsConstructor
public class BadgeAwardStore {
    private final BadgeRepository badges;
    private final MemberBadgeRepository earned;

    @Transactional(readOnly = true)
    public List<Badge> pending(Long memberId) {
        return badges.findUnawardedFirstRecords(memberId);
    }

    @Transactional(readOnly = true)
    public List<Badge> pendingByConditionKind(Long memberId, String kind) {
        return badges.findUnawardedByConditionKind(memberId, kind);
    }

    /** 방금 저장한 분류의 미지급 첫 기록 뱃지만 읽는다. 저장 시점 지급이 쓴다. */
    @Transactional(readOnly = true)
    public List<Badge> pendingInCategory(Long memberId, String category) {
        return badges.findUnawardedFirstRecordsByCategory(memberId, category);
    }

    /** 실패한 트랜잭션의 조회 결과 대신 새로 커밋된 획득 사실을 확인해야 한다. */
    @Transactional(readOnly = true)
    public boolean exists(Long memberId, Long badgeId) {
        return earned.existsByMemberIdAndBadgeId(memberId, badgeId);
    }
}
