package com.ssafy.kkugi.infrastructure.fcm;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.SendResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Firebase Admin SDK로 보낸다(ADR-0030 결정 5). 알림 필드 없이 데이터 메시지만 보내고 Android 우선순위를 높음으로 둔다. 폰이 앱 안에서 대상
 * 회원을 확인한 뒤 알림을 만들기 때문이다(모델 문서 2.2·4장).
 *
 * <p>스프링이 빈을 내릴 때 {@link #close()}로 Firebase 앱을 지운다.
 */
class FirebaseFcmClient implements FcmClient, AutoCloseable {

    private final FirebaseApp app;
    private final FirebaseMessaging messaging;

    FirebaseFcmClient(FirebaseApp app) {
        this.app = app;
        this.messaging = FirebaseMessaging.getInstance(app);
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public List<Delivery> send(List<String> tokens, Map<String, String> data) throws FcmException {
        MulticastMessage message =
                MulticastMessage.builder()
                        .addAllTokens(tokens)
                        .putAllData(data)
                        .setAndroidConfig(
                                AndroidConfig.builder()
                                        .setPriority(AndroidConfig.Priority.HIGH)
                                        .build())
                        .build();
        BatchResponse response;
        try {
            response = messaging.sendEachForMulticast(message);
        } catch (FirebaseMessagingException e) {
            throw new FcmException(errorCode(e), e);
        }
        List<SendResponse> responses = response.getResponses();
        List<Delivery> deliveries = new ArrayList<>(tokens.size());
        for (int i = 0; i < tokens.size(); i++) {
            SendResponse each = responses.get(i);
            String errorCode = each.isSuccessful() ? null : errorCode(each.getException());
            deliveries.add(new Delivery(tokens.get(i), errorCode));
        }
        return deliveries;
    }

    @Override
    public void close() {
        app.delete();
    }

    /**
     * FCM 오류 코드(예: {@code UNREGISTERED})가 있으면 그것을, 없으면 일반 오류 코드(예: 키 폐기·권한 부족의 {@code
     * PERMISSION_DENIED}, {@code UNAUTHENTICATED})를 돌려준다. 예외 메시지는 쓰지 않는다(리뷰 V2).
     */
    static String errorCode(FirebaseMessagingException e) {
        if (e == null) {
            return "UNKNOWN";
        }
        if (e.getMessagingErrorCode() != null) {
            return e.getMessagingErrorCode().name();
        }
        return e.getErrorCode() == null ? "UNKNOWN" : e.getErrorCode().name();
    }
}
