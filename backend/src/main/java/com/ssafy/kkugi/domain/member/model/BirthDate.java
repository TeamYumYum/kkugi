package com.ssafy.kkugi.domain.member.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;
import java.time.Period;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 생년월일. 미래가 아니고 오늘(한국 시간) 기준 만 14세 이상이다(Q-MEMBER-04·12, REQ-NF-06, 모델 문서 1.2). */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BirthDate {

    static final int MIN_AGE = 14;

    /** 이보다 이른 날짜는 잘못 들어온 값으로 본다. DB DATE 범위 밖 값이 저장되며 바뀌는 것도 막는다(Q-MEMBER-12). */
    static final LocalDate EARLIEST = LocalDate.of(1900, 1, 1);

    @Column(name = "birth_date", nullable = false)
    private LocalDate value;

    private BirthDate(LocalDate value) {
        this.value = value;
    }

    /**
     * 1900-01-01보다 이르면 {@link ErrorCode#INVALID_INPUT}, 미래면 {@link
     * ErrorCode#MEMBER_BIRTH_DATE_IN_FUTURE}, 만 14세 미만이면 {@link ErrorCode#MEMBER_UNDER_MIN_AGE}. 만
     * 나이는 {@link Period}로 세므로 2월 29일생은 평년 3월 1일에 한 살을 더 먹는다.
     *
     * @param today 호출자가 정한 한국 시간 오늘
     */
    public static BirthDate of(LocalDate value, LocalDate today) {
        if (value == null || today == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "생년월일과 기준일이 필요하다");
        }
        if (value.isBefore(EARLIEST)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "생년월일은 1900-01-01 이후여야 한다");
        }
        if (value.isAfter(today)) {
            throw new BusinessException(ErrorCode.MEMBER_BIRTH_DATE_IN_FUTURE);
        }
        if (Period.between(value, today).getYears() < MIN_AGE) {
            throw new BusinessException(ErrorCode.MEMBER_UNDER_MIN_AGE);
        }
        return new BirthDate(value);
    }
}
