package com.ssafy.kkugi.domain.member.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 플랜 T1~T7. 닉네임 규칙은 값 객체가 지킨다(ADR-0016, Q-MEMBER-05).
class NicknameTest {

    private static final String THUMBS_UP = "👍";
    private static final String LIGHT_SKIN_TONE = "🏻";

    // T1
    @Test
    void collapsesAndTrimsPlainSpaces() {
        assertThat(Nickname.of("  꾸기   왕 ").getValue()).isEqualTo("꾸기 왕");
    }

    // T2
    @ParameterizedTest
    @ValueSource(strings = {"a", "   ", "", " a "})
    void rejectsShorterThanTwo(String raw) {
        assertRejected(raw, ErrorCode.MEMBER_NICKNAME_LENGTH);
    }

    // T3
    @ParameterizedTest
    @ValueSource(strings = {"꾸기", "가나다라마바사아자차카타"})
    void acceptsTwoToTwelve(String raw) {
        assertThat(Nickname.of(raw).getValue()).isEqualTo(raw);
    }

    // T4
    @Test
    void rejectsLongerThanTwelve() {
        assertRejected("가나다라마바사아자차카타파", ErrorCode.MEMBER_NICKNAME_LENGTH);
    }

    // T5. 피부색이 붙은 이모지는 코드 포인트 둘이다
    @Test
    void countsCodePoints() {
        assertThat(Nickname.of("꾸기" + THUMBS_UP).getValue()).isEqualTo("꾸기" + THUMBS_UP);
        assertThat(Nickname.of(THUMBS_UP + LIGHT_SKIN_TONE).getValue())
                .isEqualTo(THUMBS_UP + LIGHT_SKIN_TONE);
        assertRejected(THUMBS_UP, ErrorCode.MEMBER_NICKNAME_LENGTH);
        assertThat(Nickname.of(THUMBS_UP.repeat(12)).getValue()).isEqualTo(THUMBS_UP.repeat(12));
        assertRejected(THUMBS_UP.repeat(13), ErrorCode.MEMBER_NICKNAME_LENGTH);
    }

    // T6. 탭과 줄바꿈은 정리 대상 공백이 아니라 제어 문자다
    @ParameterizedTest
    @ValueSource(strings = {"꾸기\t왕", "꾸기\n왕", "꾸기\u0007왕", "\t꾸기왕"})
    void rejectsControlCharacters(String raw) {
        assertRejected(raw, ErrorCode.MEMBER_NICKNAME_CHARACTER);
    }

    // 짝 없는 서로게이트는 utf8mb4에 저장하면 ?로 바뀐다
    @ParameterizedTest
    @ValueSource(strings = {"a\uD800", "\uDC00가"})
    void rejectsUnpairedSurrogates(String raw) {
        assertRejected(raw, ErrorCode.MEMBER_NICKNAME_CHARACTER);
    }

    // T7
    @Test
    void rejectsNull() {
        assertRejected(null, ErrorCode.MEMBER_NICKNAME_LENGTH);
    }

    @Test
    void sameNormalizedValueIsEqual() {
        assertThat(Nickname.of("꾸기 왕")).isEqualTo(Nickname.of(" 꾸기  왕"));
    }

    private static void assertRejected(String raw, ErrorCode expected) {
        assertThatThrownBy(() -> Nickname.of(raw))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(expected);
    }
}
