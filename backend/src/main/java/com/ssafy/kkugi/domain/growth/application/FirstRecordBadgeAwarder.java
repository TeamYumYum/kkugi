package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.Badge;
import lombok.RequiredArgsConstructor;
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
 * <p>지급한 뱃지를 돌려주지 않는다. 저장 응답의 {@code newBadges}는 {@link FirstRecordBadgeQuery}의 조회 결과로 만들기
 * 때문이다(S15P31E101-790 플랜 D5).
 *
 * <p>지급에 실패하면 예외를 그대로 던진다. 예외를 여기서 삼키면 부르는 쪽이 실패를 모르고 조회해, Growth 이벤트 핸들러와의 순서에 따라 응답이
 * 달라진다(S15P31E101-790 리뷰 U2). 놓친 지급은 Growth 이벤트 핸들러({@code RecordBadgeAwardHandler})가 다시 전달받아 준다.
 */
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
     * <p>이미 받았으면 조회에서 빠지므로 두 번 주지 않는다. 다른 요청이나 Growth 이벤트 핸들러가 같은 뱃지를 먼저 지급해 유일 제약에 걸린 경우는 실패가 아니므로
     * 넘어간다. 그 밖의 실패는 예외로 나간다. 그때까지 지급한 뱃지는 저장된 채로 남고, 남은 지급은 Growth 이벤트 핸들러가 다시 전달받아 준다.
     *
     * @param memberId 저장한 회원
     * @param category 방금 저장한 기록의 분류. {@code DIET} 또는 {@code WORKOUT}
     * @throws RuntimeException 미지급 조회나 지급 저장에 실패한 경우
     */
    public void award(Long memberId, String category) {
        for (Badge badge : store.pendingInCategory(memberId, category)) {
            if (!memberLocks.prepare(memberId)) {
                // 잠금 행이 사라졌다면 그 회원의 Growth 자료가 정리된 뒤다. 더 줄 것이 없다
                return;
            }
            try {
                recorder.award(memberId, badge, awardTime.now());
            } catch (DataIntegrityViolationException e) {
                // 동시 지급의 유일 제약 경합만 무시하고 다른 저장 실패는 드러낸다. 경합에 진 건은 남이 이미 준 것이다
                if (!store.exists(memberId, badge.getId())) {
                    throw e;
                }
            }
        }
    }
}
