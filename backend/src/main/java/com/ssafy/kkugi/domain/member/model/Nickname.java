package com.ssafy.kkugi.domain.member.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 닉네임({@code member.nickname}, 모델 문서 1.2). 앞뒤 일반 공백(U+0020)을 지우고 이어진 일반 공백을 한 칸으로 줄인 값을 보관한다. 글자 수는
 * 유니코드 코드 포인트 수로 2 이상 12 이하이고, 제어 문자(유니코드 Cc)와 짝 없는 서로게이트는 쓸 수 없다. 다른 회원과 같아도 된다(Q-MEMBER-05·06).
 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Nickname {

    static final int MIN_LENGTH = 2;
    static final int MAX_LENGTH = 12;

    @Column(name = "nickname", length = 50)
    private String value;

    private Nickname(String value) {
        this.value = value;
    }

    /**
     * 길이가 맞지 않으면 {@link ErrorCode#MEMBER_NICKNAME_LENGTH}, 쓸 수 없는 문자가 있으면 {@link
     * ErrorCode#MEMBER_NICKNAME_CHARACTER}. 탭과 줄바꿈은 정리 대상 공백이 아니라 제어 문자다.
     */
    public static Nickname of(String raw) {
        if (raw == null) {
            throw new BusinessException(ErrorCode.MEMBER_NICKNAME_LENGTH);
        }
        if (raw.codePoints().anyMatch(Nickname::isForbidden)) {
            throw new BusinessException(ErrorCode.MEMBER_NICKNAME_CHARACTER);
        }
        String normalized = trimSpaces(raw).replaceAll(" {2,}", " ");
        int length = normalized.codePointCount(0, normalized.length());
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            throw new BusinessException(ErrorCode.MEMBER_NICKNAME_LENGTH);
        }
        return new Nickname(normalized);
    }

    /** 제어 문자(Cc)와 짝 없는 서로게이트. 짝 없는 서로게이트는 utf8mb4에 저장하면 {@code ?}로 바뀐다(Q-MEMBER-05). */
    private static boolean isForbidden(int codePoint) {
        return Character.isISOControl(codePoint)
                || Character.getType(codePoint) == Character.SURROGATE;
    }

    /** {@link String#strip()}은 U+0020 밖의 공백도 지우므로 일반 공백만 지운다. */
    private static String trimSpaces(String raw) {
        int start = 0;
        int end = raw.length();
        while (start < end && raw.charAt(start) == ' ') {
            start++;
        }
        while (end > start && raw.charAt(end - 1) == ' ') {
            end--;
        }
        return raw.substring(start, end);
    }
}
