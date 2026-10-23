package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.event.MemberProfileChanged;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.MemberWeightKg;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 프로필 조회·수정 유스케이스(REQ-MEMBER-08). 수정은 회원을 쓰기 잠금으로 읽으므로, 겹치면 뒤쪽이 앞쪽의 커밋을 기다린 뒤 프로필 전체를 덮어써 나중에 저장한
 * 쪽이 이긴다(모델 문서 2.2). 잠금 없이 읽으면 두 요청의 바뀐 칸만 각각 저장되어 값이 섞인다. 프로필 몸무게를 고쳐도 Coaching의 체중 기록은 만들지 않는다.
 * 반대로 가장 최근 체중 기록은 {@link #syncWeight}로 프로필 몸무게에 반영한다(S15P31E101-230).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberProfileService {

    private final MemberRepository memberRepository;
    private final MemberClock clock;
    private final ApplicationEventPublisher eventPublisher;

    /** 온보딩 전이면 {@link ErrorCode#MEMBER_NOT_ONBOARDED}. */
    @Transactional(readOnly = true)
    public Member getProfile(Long memberId) {
        Member member = find(memberId);
        if (!member.isOnboarded()) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_ONBOARDED);
        }
        return member;
    }

    /** 건강 목표나 신체 정보가 실제로 바뀌었을 때만 {@link MemberProfileChanged}를 발행한다(Q-MEMBER-08). */
    @Transactional
    public Member updateProfile(Long memberId, ProfileCommand command) {
        Member member =
                memberRepository
                        .findByIdForUpdate(memberId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "회원을 찾을 수 없다"));
        BodyInfo bodyInfo = command.toBodyInfo(clock.today());
        boolean changed =
                member.updateProfile(command.toNickname(), bodyInfo, command.healthGoal());
        if (changed) {
            eventPublisher.publishEvent(new MemberProfileChanged(member.getId()));
        }
        return member;
    }

    /**
     * 가장 최근 체중 기록으로 프로필 몸무게를 맞춘다(S15P31E101-230). Coaching의 체중 기록이 커밋된 뒤 {@code
     * WeightRecordedHandler}가 부른다. 커밋 뒤 콜백에서는 끝난 트랜잭션에 참여하면 저장되지 않으므로 새 트랜잭션을 연다. 프로필 수정과 같은 쓰기
     * 잠금으로 읽어 겹치면 차례로 저장된다.
     *
     * <p>회원이 고친 것이 아니므로 {@link MemberProfileChanged}를 발행하지 않는다. 목표 다시 계산 안내(REQ-COACH-17)가 기록할 때마다
     * 뜨지 않게 하려는 것이다. 회원이 없거나 온보딩 전이면 경고만 남기고 건너뛴다. API로는 온보딩 전 회원이 체중을 기록할 수 없다.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void syncWeight(Long memberId, BigDecimal weightKg) {
        Member member = memberRepository.findByIdForUpdate(memberId).orElse(null);
        if (member == null || !member.isOnboarded()) {
            log.warn("프로필이 없어 체중 기록을 몸무게에 반영하지 않는다. memberId={}", memberId);
            return;
        }
        member.syncWeight(MemberWeightKg.of(weightKg));
    }

    private Member find(Long memberId) {
        return memberRepository
                .findById(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "회원을 찾을 수 없다"));
    }
}
