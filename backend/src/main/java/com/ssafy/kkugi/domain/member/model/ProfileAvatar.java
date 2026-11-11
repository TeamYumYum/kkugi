package com.ssafy.kkugi.domain.member.model;

import com.fasterxml.jackson.annotation.JsonCreator;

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
    CURIOUS;

    /**
     * 요청 본문의 그림 이름을 읽는다. 이름이 정확히 같을 때만 받는다. Jackson 기본 동작은 {@code 2}나 {@code "2"}를 enum 순서로 해석하므로,
     * 그런 값은 여기서 거절해 요청 해석 오류({@code INVALID_INPUT})가 되게 한다(S15P31E101-631).
     */
    @JsonCreator
    public static ProfileAvatar fromName(String name) {
        for (ProfileAvatar avatar : values()) {
            if (avatar.name().equals(name)) {
                return avatar;
            }
        }
        throw new IllegalArgumentException("Unknown profile avatar: " + name);
    }
}
