package com.ssafy.kkugi.domain.member.model;

/**
 * 프로필 그림(Q-MEMBER-14, 2026-10-28 다시 정함). 회원은 정해진 꾸기 그림 묶음에서만 고르고 직접 사진을 올리지 않는다. 이름은 {@code
 * docs/assets/kkugi-character/poses}의 그림에 대응하며 화난 얼굴은 넣지 않는다(S15P31E101-336 플랜 D2).
 */
public enum ProfileAvatar {
    /** 정면 그림. 온보딩한 회원의 기본값이다. */
    FRONT,
    IDLE,
    SMILE,
    SPARK,
    WINK,
    WOW,
    CALM,
    /** 물음표와 함께 궁금해하는 얼굴(f-q). */
    CURIOUS
}
