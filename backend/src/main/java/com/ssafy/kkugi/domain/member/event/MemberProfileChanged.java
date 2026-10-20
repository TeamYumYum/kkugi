package com.ssafy.kkugi.domain.member.event;

/**
 * 회원의 건강 목표나 신체 정보가 바뀌었다(Q-MEMBER-08, 모델 문서 2.2). 닉네임만 바뀌거나 같은 값으로 저장하면 나가지 않는다. 수정이 커밋된 뒤에만 구독자에게
 * 전달된다. 회원 ID만 싣고, Coaching은 받으면 재계산 대기를 켠다(REQ-COACH-17).
 *
 * @param memberId 프로필을 고친 회원
 */
public record MemberProfileChanged(Long memberId) {}
