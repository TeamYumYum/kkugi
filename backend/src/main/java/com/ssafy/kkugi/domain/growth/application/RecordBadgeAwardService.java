package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.Badge;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 식사나 운동 기록이 커밋된 뒤, 그 분류에서 받을 수 있는 뱃지를 준다(S15P31E101-790 플랜 D7, REQ-GROWTH-08).
 *
 * <p>기록 이벤트 핸들러({@code RecordBadgeAwardHandler})가 부른다. 방금 기록한 분류의 미지급 첫 기록 뱃지와, 그 분류의 누적 뱃지 가운데 지금
 * 조건을 넘은 것을 함께 준다. 식사는 누적 단백질({@code PROTEIN_G}), 운동은 누적 볼륨({@code VOLUME_KG})을 본다.
 *
 * <p>여기에 {@code @Transactional}을 두지 않는다. {@link BadgeAwarder#award}는 바깥 트랜잭션이 있으면 예외를 던진다. 잠금 행 준비와
 * 지급이 유일 제약 경합을 예외로 받아 넘기는데, 그 예외가 바깥 트랜잭션까지 롤백 전용으로 만들기 때문이다. 그래서 읽기와 쓰기는 하위 부품({@link
 * BadgeAwardStore}, {@link GrowthMemberLocks}, {@link GrowthRecorder})이 각자 짧은 트랜잭션으로 연다.
 *
 * <p><b>예외를 잡지 않는다.</b> 예외가 핸들러 밖으로 나가야 발행 기록이 처리되지 않은 채 남아 다시 전달된다(S15P31E101-792 플랜 D3). 예외를 잡아
 * 로그만 남기면 처리됨이 되어 그 지급은 다시 시도되지 않는다.
 *
 * <p>같은 이벤트가 두 번 올 수 있고 이벤트 사이의 순서도 보장되지 않는다(792 플랜 D4). 그래서 이벤트 본문은 회원과 분류를 고르는 데만 쓰고, 지급 여부는 지금
 * DB의 미지급 목록과 누적 합계로 판단한다. 이미 받은 뱃지는 미지급 조회에서 빠지고, 동시에 지급하려던 쪽은 {@code member_badge} 유일 제약으로 한 번만
 * 지급된다.
 *
 * <p>탈퇴한 회원은 {@link BadgeAwarder#award}가 지급 없이 정상으로 돌아온다. 다시 전달해도 소용없는 경우이므로 예외를 던지지 않고 처리됨이 되게
 * 한다(플랜 D11).
 */
@Service
@RequiredArgsConstructor
public class RecordBadgeAwardService {
    private final BadgeAwardStore store;
    private final BadgeAwarder badgeAwarder;

    /**
     * @param memberId 기록한 회원
     * @param category 기록의 분류. {@code DIET} 또는 {@code WORKOUT}
     */
    public void awardAfterRecord(Long memberId, String category) {
        List<Badge> badges = new ArrayList<>(store.pendingInCategory(memberId, category));
        String cumulativeKind = cumulativeKindOf(category);
        if (cumulativeKind != null) {
            badges.addAll(badgeAwarder.eligibleCumulative(memberId, cumulativeKind));
        }
        badgeAwarder.award(memberId, badges);
    }

    /** 분류마다 기록으로 늘어나는 누적 조건. 운동은 볼륨, 식사는 단백질이다 */
    private static String cumulativeKindOf(String category) {
        return switch (category) {
            case "WORKOUT" -> "VOLUME_KG";
            case "DIET" -> "PROTEIN_G";
            default -> null;
        };
    }
}
