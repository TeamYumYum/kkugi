package com.ssafy.kkugi.infrastructure.fcm;

import java.util.List;
import java.util.Map;

/**
 * Firebase 호출 경계(S15P31E101-362 플랜 D9). 발송 판단과 토큰 정리는 {@link FcmNotifier}가 하고, 이 인터페이스는 받은 토큰들에 데이터
 * 메시지를 보내고 토큰마다 결과만 돌려준다.
 */
interface FcmClient {

    /** 서비스 계정 키가 있어 실제로 보낼 수 있는가. */
    boolean enabled();

    /**
     * @return 토큰마다 한 건. 순서는 {@code tokens}와 같다
     */
    List<Delivery> send(List<String> tokens, Map<String, String> data) throws FcmException;

    /**
     * 토큰 하나의 발송 결과.
     *
     * @param errorCode 실패했을 때 FCM 오류 코드 이름(예: {@code UNREGISTERED}). 성공이면 {@code null}
     */
    record Delivery(String token, String errorCode) {

        boolean succeeded() {
            return errorCode == null;
        }
    }

    /** 요청 전체가 실패했다. 메시지는 오류 코드뿐이고 토큰이나 키를 넣지 않는다. */
    final class FcmException extends Exception {

        private final String errorCode;

        FcmException(String errorCode, Throwable cause) {
            super(errorCode, cause);
            this.errorCode = errorCode;
        }

        String errorCode() {
            return errorCode;
        }
    }
}
