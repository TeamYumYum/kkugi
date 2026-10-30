package com.ssafy.kkugi.infrastructure.fcm;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.api.client.http.LowLevelHttpRequest;
import com.google.api.client.http.LowLevelHttpResponse;
import com.google.api.client.testing.http.MockHttpTransport;
import com.google.api.client.testing.http.MockLowLevelHttpRequest;
import com.google.api.client.testing.http.MockLowLevelHttpResponse;
import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// S15P31E101-362 플랜 T6·T7(Firebase 쪽). 가짜 HTTP 전송으로 SDK가 실제로 보내는 요청 본문과, FCM 오류 응답이 오류 코드로 바뀌는지 본다.
// 네트워크를 쓰지 않는다.
class FirebaseFcmClientTest {

    private static final String UNREGISTERED_BODY =
            """
            {"error":{"code":404,"message":"Requested entity was not found.","status":"NOT_FOUND",\
            "details":[{"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError",\
            "errorCode":"UNREGISTERED"}]}}""";

    private static final String PERMISSION_DENIED_BODY =
            """
            {"error":{"code":403,"message":"Permission denied.","status":"PERMISSION_DENIED"}}""";

    private final List<String> requestBodies = new CopyOnWriteArrayList<>();
    private FirebaseApp app;
    private FirebaseFcmClient client;

    @BeforeEach
    void setUp() {
        MockHttpTransport transport =
                new MockHttpTransport() {
                    @Override
                    public LowLevelHttpRequest buildRequest(String method, String url) {
                        return new MockLowLevelHttpRequest(url) {
                            @Override
                            public LowLevelHttpResponse execute() throws java.io.IOException {
                                String body = getContentAsString();
                                requestBodies.add(body);
                                if (body.contains("denied-token")) {
                                    return new MockLowLevelHttpResponse()
                                            .setStatusCode(403)
                                            .setContentType("application/json")
                                            .setContent(PERMISSION_DENIED_BODY);
                                }
                                if (body.contains("dead-token")) {
                                    return new MockLowLevelHttpResponse()
                                            .setStatusCode(404)
                                            .setContentType("application/json")
                                            .setContent(UNREGISTERED_BODY);
                                }
                                return new MockLowLevelHttpResponse()
                                        .setContentType("application/json")
                                        .setContent(
                                                "{\"name\":\"projects/kkugi-test/messages/1\"}");
                            }
                        };
                    }
                };
        FirebaseOptions options =
                FirebaseOptions.builder()
                        .setCredentials(
                                GoogleCredentials.create(
                                        new AccessToken("test", new Date(Long.MAX_VALUE / 2))))
                        .setProjectId("kkugi-test")
                        .setHttpTransport(transport)
                        .build();
        app = FirebaseApp.initializeApp(options, "fcm-client-test-" + UUID.randomUUID());
        client = new FirebaseFcmClient(app);
    }

    @AfterEach
    void tearDown() {
        client.close();
    }

    // 리뷰 V2. 폐기된 키나 권한 없는 키는 FCM 전용 코드 없이 일반 오류 코드로 온다. 문자열 "null"이 아니라 그 코드를 돌려준다
    @Test
    void 권한_오류는_일반_오류_코드로_돌려준다() throws Exception {
        List<FcmClient.Delivery> deliveries =
                client.send(List.of("denied-token"), Map.of("key", "K"));

        assertThat(deliveries)
                .singleElement()
                .extracting(FcmClient.Delivery::errorCode)
                .isEqualTo("PERMISSION_DENIED");
    }

    @Test
    void 닫으면_Firebase_앱을_지운다() {
        String name = app.getName();
        FirebaseOptions options = app.getOptions();

        client.close();

        assertThat(FirebaseApp.getApps()).noneMatch(each -> each.getName().equals(name));
        // tearDown이 다시 닫을 수 있게 같은 이름으로 새로 만든다
        app = FirebaseApp.initializeApp(options, name);
        client = new FirebaseFcmClient(app);
    }

    @Test
    void 데이터_메시지로_보내고_우선순위가_높다() throws Exception {
        List<FcmClient.Delivery> deliveries =
                client.send(List.of("token-a", "token-b"), Map.of("memberId", "7", "key", "K"));

        assertThat(deliveries).allMatch(FcmClient.Delivery::succeeded);
        assertThat(requestBodies).hasSize(2);
        assertThat(requestBodies)
                .allSatisfy(
                        body ->
                                assertThat(body)
                                        .contains("\"data\"")
                                        .contains("\"memberId\":\"7\"")
                                        .contains("\"priority\":\"high\"")
                                        .doesNotContain("\"notification\""));
    }

    @Test
    void 등록되지_않은_토큰은_오류_코드로_돌려준다() throws Exception {
        List<FcmClient.Delivery> deliveries =
                client.send(List.of("live-token", "dead-token"), Map.of("key", "K"));

        assertThat(deliveries)
                .extracting(FcmClient.Delivery::token, FcmClient.Delivery::errorCode)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("live-token", null),
                        org.assertj.core.groups.Tuple.tuple("dead-token", "UNREGISTERED"));
    }
}
