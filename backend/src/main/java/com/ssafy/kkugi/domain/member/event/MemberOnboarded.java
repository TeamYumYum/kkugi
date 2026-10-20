package com.ssafy.kkugi.domain.member.event;

/**
 * 회원이 온보딩을 마쳤다(ADR-0008, 모델 문서 2.2). 온보딩이 커밋된 뒤에만 구독자에게 전달된다. 회원 ID만 싣고, 구독자는 필요한 값을 프로필 공개 조회로
 * 읽는다. Coaching은 코칭 계획을 만들고 Growth는 꾸기를 시작한다.
 *
 * @param memberId 온보딩을 마친 회원
 */
public record MemberOnboarded(Long memberId) {}
