package com.ssafy.kkugi.domain.meal.model;

/** Meal 업무 규칙 위반. 구체 타입이 실패 이유를 나타내며 HTTP 응답으로의 변환은 경계에서 수행한다. */
public abstract sealed class MealException extends RuntimeException {
    private MealException(String message) {
        super(message);
    }

    public static final class EatenAtOutOfRange extends MealException {
        public EatenAtOutOfRange() {
            super("식사한 시각은 오늘 0시부터 지금까지만 정할 수 있다");
        }
    }

    public static final class ItemRequired extends MealException {
        public ItemRequired() {
            super("식사에는 음식이 하나 이상 있어야 한다");
        }
    }

    public static final class PastDayLocked extends MealException {
        public PastDayLocked() {
            super("지난 날짜의 식사는 고치거나 지울 수 없다");
        }
    }

    public static final class AlreadyDeleted extends MealException {
        public AlreadyDeleted() {
            super("이미 지운 식사다");
        }
    }

    public static final class ClientUuidConflict extends MealException {
        public ClientUuidConflict() {
            super("다른 회원이 이미 쓴 식사 UUID다");
        }
    }

    public static final class ClientRevisionConflict extends MealException {
        public ClientRevisionConflict() {
            super("같은 저장 순번으로 다른 내용을 보냈다");
        }
    }

    public static final class PhotoRecognitionConflict extends MealException {
        public PhotoRecognitionConflict() {
            super("사진 인식은 식사 하나에만 쓰고, 식사의 사진은 바꿀 수 없다");
        }
    }
}
