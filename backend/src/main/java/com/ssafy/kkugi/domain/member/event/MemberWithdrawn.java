package com.ssafy.kkugi.domain.member.event;

/**
 * 회원이 탈퇴했다(REQ-MEMBER-10, ADR-0008). 탈퇴가 커밋된 뒤에만 구독자에게 전달되고, 회원 하나에 한 번만 발행된다. 구독자는 그 회원의 자기 데이터를
 * 지우거나 회원과의 연결을 끊는다(Q-NF-04). 같은 이벤트를 두 번 받아도 결과가 같아야 한다.
 *
 * @param memberId 탈퇴한 회원
 */
public record MemberWithdrawn(Long memberId) {}
