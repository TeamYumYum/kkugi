package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.Badge;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 기록을 저장한 그 자리에서 첫 기록 뱃지를 준다(REQ-GROWTH-08).
 *
 * <p>{@link BadgeAwarder}와 달리 <b>조건을 되묻지 않는다.</b> 부르는 쪽이 방금 그 분류의 기록을 저장했기 때문이다. 그래서 이 클래스는 Meal과
 * Workout을 전혀 모른다. 되물으면 Meal·Workout → Growth → Meal·Workout 순환이 생기고(컨텍스트 맵 5장), 뱃지 하나를 주려고 최대
 * 366일치 기록을 읽어 저장이 느려진다(S15P31E101-589 리뷰 R2).
 *
 * <p>여기에 트랜잭션을 두지 않는다. 저장 트랜잭션이 끝난 뒤 컨트롤러에서 부르고, 실제 읽기와 쓰기는 {@link BadgeAwardStore}와 {@link
 * GrowthRecorder}가 짧게 연다. 트랜잭션을 두면 한 요청이 연결을 둘 이상 쥐어 연결 풀이 바닥난다(S15P31E101-454 리뷰 R1 F1 · R2 F1).
 *
 * <p>이 호출이 새로 준 뱃지만 돌려준다. 다른 요청이 먼저 준 뱃지는 담지 않는다. 그래야 두 요청이 겹쳐도 한쪽만 알린다. 저장 응답의 {@code newBadges}는
 * 이 반환값이 아니라 {@link FirstRecordBadgeQuery}의 조회 결과로 만든다(S15P31E101-790 플랜 D5).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FirstRecordBadgeAwarder {
    private final BadgeAwardStore store;
    private final GrowthRecorder recorder;
    private final GrowthMemberLocks memberLocks;
    private final GrowthAwardTime awardTime;

    /**
     * 방금 저장한 분류의 첫 기록 뱃지를 준다.
     *
     * <p>이미 받았으면 조회에서 빠지므로 두 번 주지 않는다. 지급 도중 예외가 나도 그때까지 준 뱃지는 돌려준다(리뷰 R1 F4). 놓친 지급은 Growth 이벤트
     * 핸들러({@code RecordBadgeAwardHandler})가 다시 전달받아 준다.
     *
     * @param memberId 저장한 회원
     * @param category 방금 저장한 기록의 분류. {@code DIET} 또는 {@code WORKOUT}
     * @return 이 호출이 새로 지급한 뱃지. 준 것이 없으면 빈 목록
     */
    public List<GrowthBadge> award(Long memberId, String category) {
        List<Badge> pending = store.pendingInCategory(memberId, category);
        if (pending.isEmpty()) {
            return List.of();
        }
        List<GrowthBadge> awarded = new ArrayList<>();
        try {
            for (Badge badge : pending) {
                if (!memberLocks.prepare(memberId)) {
                    // 잠금 행이 사라졌다면 그 회원의 Growth 자료가 정리된 뒤다. 더 줄 것이 없다
                    break;
                }
                LocalDateTime earnedAt = awardTime.now();
                try {
                    if (recorder.award(memberId, badge, earnedAt)) {
                        awarded.add(GrowthBadge.awarded(badge, earnedAt));
                    }
                } catch (DataIntegrityViolationException e) {
                    // 동시 지급의 유일 제약 경합만 무시하고 다른 저장 실패는 드러낸다.
                    // 경합에 진 건은 남이 준 것이므로 새로 받은 목록에 넣지 않는다.
                    if (!store.exists(memberId, badge.getId())) {
                        throw e;
                    }
                }
            }
        } catch (RuntimeException e) {
            // 남은 뱃지를 못 주더라도 이미 준 것은 돌려준다. 놓친 지급은 Growth 이벤트 핸들러가 다시 전달받아 준다
            log.error(
                    "첫 기록 뱃지 지급이 중간에 멈췄다. 놓친 지급은 기록 이벤트 핸들러가 다시 준다. memberId={} category={} awarded={}",
                    memberId,
                    category,
                    awarded.size(),
                    e);
        }
        return List.copyOf(awarded);
    }
}
