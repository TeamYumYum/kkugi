package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.event.MemberProfileChanged;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.ProfileAvatar;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 프로필 조회·수정 유스케이스(REQ-MEMBER-08). 수정은 회원을 쓰기 잠금으로 읽으므로, 겹치면 뒤쪽이 앞쪽의 커밋을 기다린 뒤 프로필 전체를 덮어써 나중에 저장한
 * 쪽이 이긴다(모델 문서 2.2). 잠금 없이 읽으면 두 요청의 바뀐 칸만 각각 저장되어 값이 섞인다. 몸무게는 고치지 않는다. 프로필의 몸무게는 온보딩 시작 체중이고, 현재
 * 몸무게는 Coaching 체중 기록이 갖는다(S15P31E101-237).
 */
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

    /**
     * 건강 목표나 신체 정보가 실제로 바뀌었을 때만 {@link MemberProfileChanged}를 발행한다(Q-MEMBER-08). 저장된 시작 체중을 그대로
     * 넣으므로 몸무게는 바뀌지 않고, 변경 판정에도 들어가지 않는다. 온보딩 전이면 {@link ErrorCode#MEMBER_NOT_ONBOARDED}.
     */
    @Transactional
    public Member updateProfile(Long memberId, ProfileUpdateCommand command) {
        Member member =
                memberRepository
                        .findByIdForUpdate(memberId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "회원을 찾을 수 없다"));
        if (!member.isOnboarded()) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_ONBOARDED);
        }
        BodyInfo bodyInfo =
                command.toBodyInfo(clock.today(), member.getProfile().getBodyInfo().getWeight());
        boolean changed =
                member.updateProfile(command.toNickname(), bodyInfo, command.healthGoal());
        if (changed) {
            eventPublisher.publishEvent(new MemberProfileChanged(member.getId()));
        }
        return member;
    }

    /**
     * 프로필 그림을 바꾼다(Q-MEMBER-14). 목표 칼로리와 관계가 없어 {@link MemberProfileChanged}를 발행하지 않는다. 프로필 수정과 같은
     * 쓰기 잠금으로 읽어, 겹친 수정이 그림을 되돌리지 않게 한다. 온보딩 전이면 {@link ErrorCode#MEMBER_NOT_ONBOARDED}.
     */
    @Transactional
    public Member changeAvatar(Long memberId, ProfileAvatar avatar) {
        Member member =
                memberRepository
                        .findByIdForUpdate(memberId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.NOT_FOUND, "회원을 찾을 수 없다"));
        member.changeAvatar(avatar);
        return member;
    }

    private Member find(Long memberId) {
        return memberRepository
                .findById(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "회원을 찾을 수 없다"));
    }
}
