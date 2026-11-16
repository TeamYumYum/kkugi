package com.ssafy.kkugi.domain.growth.application;

import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 운동·식사를 저장한 직후 그 기록으로 받을 수 있는 뱃지를 준다(S15P31E101-743).
 *
 * <p>방금 저장한 분류의 첫 기록 뱃지({@link FirstRecordBadgeAwarder})와 누적 뱃지를 차례로 준다. 운동은 누적 볼륨(VOLUME_KG), 식사는
 * 누적 단백질(PROTEIN_G)만 본다. 누적 뱃지를 성장 조회에서만 주면 저장 응답에 담기지 않아 폰이 저장 직후 축하를 띄우지 못했다.
 *
 * <p>여기에 트랜잭션을 두지 않는다. 저장 트랜잭션이 끝난 뒤 컨트롤러에서 부르고, 실제 읽기와 쓰기는 두 지급기가 짧게 연다(S15P31E101-454 리뷰 R1 F1).
 *
 * <p>이 호출이 새로 준 뱃지만 돌려준다. 다른 요청이 먼저 준 뱃지는 담지 않는다. 누적 지급이 실패해도 이미 준 첫 기록 뱃지는 돌려준다. 놓친 지급은 성장 조회가 다시
 * 준다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SaveBadgeAwarder {
    private final FirstRecordBadgeAwarder firstRecords;
    private final BadgeAwarder badgeAwarder;

    /**
     * @param memberId 저장한 회원
     * @param category 방금 저장한 기록의 분류. {@code DIET} 또는 {@code WORKOUT}
     * @return 이 호출이 새로 지급한 뱃지. 첫 기록 뒤에 누적 뱃지가 온다. 준 것이 없으면 빈 목록
     */
    public List<GrowthBadge> award(Long memberId, String category) {
        List<GrowthBadge> awarded = new ArrayList<>(firstRecords.award(memberId, category));
        String cumulativeKind = cumulativeKindOf(category);
        if (cumulativeKind == null) {
            return List.copyOf(awarded);
        }
        try {
            // 하나씩 준다. 한꺼번에 주다 중간에 실패하면 이미 커밋하고 알린 뱃지까지 응답에서 빠진다(리뷰 R2 F2)
            for (var badge : badgeAwarder.eligibleCumulative(memberId, cumulativeKind)) {
                awarded.addAll(badgeAwarder.award(memberId, List.of(badge)));
            }
        } catch (RuntimeException e) {
            log.error(
                    "저장 직후 누적 뱃지 지급이 중간에 멈췄다. 이미 준 뱃지는 응답에 담는다. memberId={} category={}"
                            + " awarded={}",
                    memberId,
                    category,
                    awarded.size(),
                    e);
        }
        return List.copyOf(awarded);
    }

    /** 분류마다 저장으로 늘어나는 누적 조건. 운동은 볼륨, 식사는 단백질이다 */
    private static String cumulativeKindOf(String category) {
        return switch (category) {
            case "WORKOUT" -> "VOLUME_KG";
            case "DIET" -> "PROTEIN_G";
            default -> null;
        };
    }
}
