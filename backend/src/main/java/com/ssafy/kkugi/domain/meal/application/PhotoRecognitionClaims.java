package com.ssafy.kkugi.domain.meal.application;

import java.util.UUID;

/**
 * 같은 요청 식별 값의 사진 인식을 한 번에 한 요청만 하게 하는 실행권 포트. 사진 인식 유스케이스가 소유하고, 구현은 공통 {@code
 * infrastructure/redis}가 한다.
 *
 * <p>실행권은 AI 중복 호출을 줄이는 장치이며 정합성을 책임지지 않는다. 실행권 없이 진행하거나 도중에 잃어도 사진 인식은 유일 제약({@code
 * uk_meal_photo_recognition_client_uuid})으로 하나만 남는다.
 */
public interface PhotoRecognitionClaims {

    /**
     * 실행권을 잡을 때까지 기다린다. 앞 요청이 있었으면 그 요청이 끝난 뒤에 돌아오므로, 부르는 쪽은 기록된 사진 인식을 다시 찾아야 한다. 실행권 저장소에 닿지 못하거나
     * 너무 오래 기다렸으면 예외 없이 {@link Outcome#BYPASSED}로 돌아온다.
     */
    Claim acquire(UUID clientUuid);

    /** 잡은 실행권. 닫으면 놓는다. */
    interface Claim extends AutoCloseable {

        Outcome outcome();

        /** 자기 실행권만 놓는다. 만료되어 다른 요청이 잡은 실행권은 건드리지 않는다. 예외를 던지지 않는다. */
        @Override
        void close();
    }

    enum Outcome {
        /** 기다리지 않고 바로 잡았다. */
        ACQUIRED,
        /** 앞 요청을 기다린 뒤 잡았다. */
        WAITED,
        /** 실행권 없이 진행한다. AI가 중복으로 불릴 수 있다. */
        BYPASSED
    }
}
