package com.ssafy.kkugi.domain.meal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 인식 영역의 상자(S15P31E101-660). 사진의 너비와 높이를 1로 본 0~1 좌표이며, 왼쪽 위가 원점이다. 상자는 사진 안에 있다.
 *
 * <p>사진 전체를 영역 하나로 인식하면 상자가 없다. 탐지한 영역은 상자가 있다(S15P31E101-661).
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RegionBox {

    static final int SCALE = 4;

    @Column(name = "box_x", precision = 5, scale = SCALE)
    private BigDecimal x;

    @Column(name = "box_y", precision = 5, scale = SCALE)
    private BigDecimal y;

    @Column(name = "box_width", precision = 5, scale = SCALE)
    private BigDecimal width;

    @Column(name = "box_height", precision = 5, scale = SCALE)
    private BigDecimal height;

    private RegionBox(BigDecimal x, BigDecimal y, BigDecimal width, BigDecimal height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    /**
     * @throws IllegalArgumentException 좌표가 0~1 밖이거나, 너비·높이가 0 이하이거나, 상자가 사진 밖으로 나가면. 인식 서버가 계약을 어긴
     *     경우다
     */
    public static RegionBox of(BigDecimal x, BigDecimal y, BigDecimal width, BigDecimal height) {
        RegionBox box =
                new RegionBox(
                        scaled(x, "x"),
                        scaled(y, "y"),
                        scaled(width, "width"),
                        scaled(height, "height"));
        if (box.width.signum() <= 0 || box.height.signum() <= 0) {
            throw new IllegalArgumentException("영역 상자의 너비와 높이는 0보다 커야 한다");
        }
        if (box.x.add(box.width).compareTo(BigDecimal.ONE) > 0
                || box.y.add(box.height).compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("영역 상자는 사진 안에 있어야 한다");
        }
        return box;
    }

    private static BigDecimal scaled(BigDecimal value, String name) {
        if (value == null || value.signum() < 0 || value.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("영역 상자의 " + name + "는 0 이상 1 이하여야 한다");
        }
        return value.setScale(SCALE, RoundingMode.HALF_UP);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof RegionBox other)) {
            return false;
        }
        return Objects.equals(x, other.x)
                && Objects.equals(y, other.y)
                && Objects.equals(width, other.width)
                && Objects.equals(height, other.height);
    }

    @Override
    public int hashCode() {
        return Objects.hash(x, y, width, height);
    }
}
