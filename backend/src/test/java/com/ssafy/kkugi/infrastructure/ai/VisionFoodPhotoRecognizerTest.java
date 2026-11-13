package com.ssafy.kkugi.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Failed;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Recognized;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.RecognizedFood;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Result;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.global.properties.AiProperties;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// 플랜 T9~T11. FastAPI /ai/vision 호출과 실패 결과로의 변환(API 규약 12장, Q-MEAL-18).
class VisionFoodPhotoRecognizerTest {

    private static final String BASE_URL = "http://ai.test:8000";
    private static final byte[] PHOTO = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};
    private static final String SUCCESS_BODY =
            """
            {"model":{"name":"nyamnyam-vision","version":"3","stage":"Production"},
             "candidates":[{"rank":1,"code":"01011001","name":"쌀밥","confidence":0.8123},
                           {"rank":2,"code":"04017001","name":"김치찌개","confidence":0.1}]}
            """;

    private MockRestServiceServer server;
    private VisionFoodPhotoRecognizer recognizer;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        recognizer =
                new VisionFoodPhotoRecognizer(
                        builder, properties(BASE_URL, Duration.ofSeconds(10)));
    }

    // T9, S15P31E101-660 T1·T2
    @Test
    void 사진을_multipart_image와_top_k_3으로_보내고_후보를_사진_전체_영역에_묶는다() {
        server.expect(requestTo(BASE_URL + "/ai/vision"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(
                        request -> {
                            String body =
                                    ((org.springframework.mock.http.client.MockClientHttpRequest)
                                                    request)
                                            .getBodyAsString(StandardCharsets.ISO_8859_1);
                            assertThat(body)
                                    .contains("name=\"image\"; filename=\"meal.jpeg\"")
                                    .contains("Content-Type: image/jpeg")
                                    .containsPattern(
                                            "name=\"top_k\"[^\n]*\r\n(?:[^\r]*\r\n)*\r\n3\r\n")
                                    .contains(new String(PHOTO, StandardCharsets.ISO_8859_1));
                        })
                .andRespond(withSuccess(SUCCESS_BODY, MediaType.APPLICATION_JSON));

        Result result = recognizer.recognize(PHOTO, PhotoFormat.JPEG);

        assertThat(result)
                .isEqualTo(
                        new Recognized(
                                "nyamnyam-vision",
                                "3",
                                "Production",
                                java.util.List.of(
                                        new FoodPhotoRecognizer.RecognizedRegion(
                                                1,
                                                null,
                                                java.util.List.of(
                                                        new RecognizedFood(
                                                                1,
                                                                "01011001",
                                                                "쌀밥",
                                                                new BigDecimal("0.8123")),
                                                        new RecognizedFood(
                                                                2,
                                                                "04017001",
                                                                "김치찌개",
                                                                new BigDecimal("0.1")))))));
        server.verify();
    }

    // T10
    @Test
    void 모델이_준비되지_않은_503은_UNAVAILABLE이다() {
        respondWith(HttpStatus.SERVICE_UNAVAILABLE);

        assertFailed(RecognitionFailure.UNAVAILABLE);
    }

    @Test
    void 사진을_받지_않은_400은_REJECTED다() {
        respondWith(HttpStatus.BAD_REQUEST);

        assertFailed(RecognitionFailure.REJECTED);
    }

    @Test
    void 추론_실패_500은_ERROR다() {
        server.expect(requestTo(BASE_URL + "/ai/vision"))
                .andRespond(
                        withServerError()
                                .body("{\"detail\":\"Vision 추론에 실패했습니다.\"}")
                                .contentType(MediaType.APPLICATION_JSON));

        assertFailed(RecognitionFailure.ERROR);
    }

    @Test
    void 해석할_수_없는_응답은_INVALID_RESPONSE다() {
        for (String body :
                new String[] {
                    "{not json",
                    "{}",
                    "{\"model\":{\"name\":\"m\",\"version\":\"1\"}}",
                    "{\"model\":{\"name\":\"m\",\"version\":\"1\"},\"candidates\":[{\"name\":\"밥\"}]}"
                }) {
            server.reset();
            server.expect(requestTo(BASE_URL + "/ai/vision"))
                    .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

            assertFailed(RecognitionFailure.INVALID_RESPONSE);
        }
    }

    // T9. 실제 소켓으로 보낸 요청은 Content-Length가 있는 multipart다. 흘려보내면 chunked가 되어 길이 없이 나간다
    @Test
    void 실제_요청은_Content_Length가_있는_multipart다() throws Exception {
        AtomicReference<String> contentLength = new AtomicReference<>();
        AtomicReference<String> transferEncoding = new AtomicReference<>();
        AtomicReference<byte[]> received = new AtomicReference<>();
        HttpServer ai = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ai.createContext(
                "/ai/vision",
                exchange -> {
                    contentLength.set(exchange.getRequestHeaders().getFirst("Content-Length"));
                    transferEncoding.set(
                            exchange.getRequestHeaders().getFirst("Transfer-Encoding"));
                    received.set(exchange.getRequestBody().readAllBytes());
                    byte[] body = SUCCESS_BODY.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        ai.start();
        try {
            VisionFoodPhotoRecognizer real =
                    new VisionFoodPhotoRecognizer(
                            properties(
                                    "http://127.0.0.1:" + ai.getAddress().getPort(),
                                    Duration.ofSeconds(5)));

            assertThat(real.recognize(PHOTO, PhotoFormat.JPEG)).isInstanceOf(Recognized.class);

            assertThat(transferEncoding.get()).isNull();
            assertThat(contentLength.get()).isEqualTo(String.valueOf(received.get().length));
            assertThat(new String(received.get(), StandardCharsets.ISO_8859_1))
                    .contains("name=\"image\"; filename=\"meal.jpeg\"")
                    .contains(new String(PHOTO, StandardCharsets.ISO_8859_1))
                    .containsPattern("name=\"top_k\"[^\n]*\r\n(?:[^\r]*\r\n)*\r\n3\r\n");
        } finally {
            ai.stop(0);
        }
    }

    // T11. 실제 소켓으로 응답 타임아웃을 확인한다. 인식 서버는 타임아웃보다 늦게 응답한다
    @Test
    void 응답_타임아웃이_지나면_TIMEOUT이고_늦은_응답을_기다리지_않는다() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        HttpServer slow = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        slow.createContext(
                "/ai/vision",
                exchange -> {
                    exchange.getRequestBody().readAllBytes();
                    try {
                        release.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    byte[] body = SUCCESS_BODY.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        slow.start();
        try {
            VisionFoodPhotoRecognizer real =
                    new VisionFoodPhotoRecognizer(
                            properties(
                                    "http://127.0.0.1:" + slow.getAddress().getPort(),
                                    Duration.ofMillis(300)));

            long started = System.nanoTime();
            Result result = real.recognize(PHOTO, PhotoFormat.JPEG);
            Duration elapsed = Duration.ofNanos(System.nanoTime() - started);

            assertThat(result).isEqualTo(new Failed(RecognitionFailure.TIMEOUT));
            assertThat(elapsed).isGreaterThanOrEqualTo(Duration.ofMillis(250));
            assertThat(elapsed).isLessThan(Duration.ofSeconds(3));
        } finally {
            release.countDown();
            slow.stop(0);
        }
    }

    @Test
    void 인식_서버에_닿지_않으면_UNAVAILABLE이다() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        VisionFoodPhotoRecognizer real =
                new VisionFoodPhotoRecognizer(
                        properties("http://127.0.0.1:" + closedPort, Duration.ofSeconds(1)));

        assertThat(real.recognize(PHOTO, PhotoFormat.JPEG))
                .isEqualTo(new Failed(RecognitionFailure.UNAVAILABLE));
    }

    private static final String BOX_A = "{\"x\":0.1,\"y\":0.1,\"width\":0.2,\"height\":0.2}";

    private static final String REGIONS_BODY =
            """
            {"model":{"name":"nyamnyam-vision","version":"3","stage":"Production"},
             "candidates":[{"rank":1,"code":"01","name":"쌀밥","confidence":0.8}],
             "regions":[
               {"region_no":1,"box":{"x":0.05,"y":0.1,"width":0.4,"height":0.5},
                "candidates":[{"rank":1,"code":"01","name":"쌀밥","confidence":0.8},
                              {"rank":2,"code":"02","name":"현미밥","confidence":0.1}]},
               {"region_no":2,"box":{"x":0.5,"y":0.1,"width":0.45,"height":0.5},
                "candidates":[{"rank":1,"code":"03","name":"김치찌개","confidence":0.7}]}]}
            """;

    // S15P31E101-661 T20
    @Test
    void sendsDetectAndMapsRegionsWithBoxes() {
        VisionFoodPhotoRecognizer detecting = recognizerWithDetect(true);
        server.expect(requestTo(BASE_URL + "/ai/vision"))
                .andExpect(
                        request ->
                                assertThat(bodyOf(request))
                                        .containsPattern(
                                                "name=\"detect\"[^\n]*\r\n(?:[^\r]*\r\n)*\r\ntrue\r\n"))
                .andRespond(withSuccess(REGIONS_BODY, MediaType.APPLICATION_JSON));

        Recognized recognized = (Recognized) detecting.recognize(PHOTO, PhotoFormat.JPEG);

        assertThat(recognized.regions()).hasSize(2);
        assertThat(recognized.regions())
                .extracting(FoodPhotoRecognizer.RecognizedRegion::regionNo)
                .containsExactly(1, 2);
        assertThat(recognized.regions().getFirst().box())
                .isEqualTo(
                        new FoodPhotoRecognizer.Box(
                                new BigDecimal("0.05"),
                                new BigDecimal("0.1"),
                                new BigDecimal("0.4"),
                                new BigDecimal("0.5")));
        assertThat(recognized.regions().getFirst().foods())
                .extracting(RecognizedFood::name)
                .containsExactly("쌀밥", "현미밥");
        assertThat(recognized.regions().get(1).box()).isNotNull();
        server.verify();
    }

    // S15P31E101-661 T20a
    @Test
    void doesNotSendDetectWhenDisabled() {
        server.expect(requestTo(BASE_URL + "/ai/vision"))
                .andExpect(request -> assertThat(bodyOf(request)).doesNotContain("name=\"detect\""))
                .andRespond(withSuccess(SUCCESS_BODY, MediaType.APPLICATION_JSON));

        Recognized recognized = (Recognized) recognizer.recognize(PHOTO, PhotoFormat.JPEG);

        assertThat(recognized.regions()).hasSize(1);
        assertThat(recognized.regions().getFirst().box()).isNull();
        server.verify();
    }

    // S15P31E101-661 T21
    @Test
    void wrapsCandidatesWhenRegionsMissing() {
        VisionFoodPhotoRecognizer detecting = recognizerWithDetect(true);
        for (String body :
                List.of(
                        SUCCESS_BODY,
                        SUCCESS_BODY.replace("\"candidates\"", "\"regions\":[],\"candidates\""))) {
            server.reset();
            server.expect(requestTo(BASE_URL + "/ai/vision"))
                    .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

            Recognized recognized = (Recognized) detecting.recognize(PHOTO, PhotoFormat.JPEG);

            assertThat(recognized.regions()).hasSize(1);
            assertThat(recognized.regions().getFirst().regionNo()).isEqualTo(1);
            assertThat(recognized.regions().getFirst().box()).isNull();
            assertThat(recognized.regions().getFirst().foods()).hasSize(2);
        }
    }

    // S15P31E101-661 T22
    @Test
    void rejectsTooManyRegionsOrInvalidBox() {
        VisionFoodPhotoRecognizer detecting = recognizerWithDetect(true);
        List<String> bodies =
                List.of(
                        regionsBody(
                                IntStream.rangeClosed(1, 7)
                                        .mapToObj(no -> region(no, BOX_A))
                                        .toList()),
                        regionsBody(
                                List.of(
                                        region(1, box("0.6", "0.1", "0.5", "0.2")),
                                        region(2, BOX_A))),
                        regionsBody(
                                List.of(
                                        region(1, box("0.1", "0.6", "0.2", "0.5")),
                                        region(2, BOX_A))),
                        regionsBody(
                                List.of(
                                        region(1, box("0.1", "0.1", "0", "0.2")),
                                        region(2, BOX_A))),
                        regionsBody(
                                List.of(
                                        region(1, box("-0.1", "0.1", "0.2", "0.2")),
                                        region(2, BOX_A))),
                        regionsBody(List.of(region(1, BOX_A), region(3, BOX_A))),
                        regionsBody(List.of(region(1, BOX_A), region(2, "null"))));
        for (String body : bodies) {
            server.reset();
            server.expect(requestTo(BASE_URL + "/ai/vision"))
                    .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

            assertThat(detecting.recognize(PHOTO, PhotoFormat.JPEG))
                    .isEqualTo(new Failed(RecognitionFailure.INVALID_RESPONSE));
        }
    }

    private VisionFoodPhotoRecognizer recognizerWithDetect(boolean detect) {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        return new VisionFoodPhotoRecognizer(
                builder,
                new AiProperties(
                        BASE_URL,
                        Duration.ofSeconds(1),
                        Duration.ofSeconds(10),
                        Duration.ofSeconds(30),
                        Duration.ofSeconds(55),
                        detect));
    }

    private static String bodyOf(org.springframework.http.client.ClientHttpRequest request) {
        return ((org.springframework.mock.http.client.MockClientHttpRequest) request)
                .getBodyAsString(StandardCharsets.ISO_8859_1);
    }

    private static String box(String x, String y, String width, String height) {
        return "{\"x\":%s,\"y\":%s,\"width\":%s,\"height\":%s}".formatted(x, y, width, height);
    }

    private static String region(int regionNo, String box) {
        return "{\"region_no\":%d,\"box\":%s,\"candidates\":[{\"rank\":1,\"code\":\"01\",\"name\":\"쌀밥%d\",\"confidence\":0.8}]}"
                .formatted(regionNo, box, regionNo);
    }

    private static String regionsBody(List<String> regions) {
        return "{\"model\":{\"name\":\"m\",\"version\":\"1\"},\"candidates\":[],\"regions\":["
                + String.join(",", regions)
                + "]}";
    }

    private void respondWith(HttpStatus status) {
        server.expect(requestTo(BASE_URL + "/ai/vision"))
                .andRespond(
                        withStatus(status)
                                .body("{\"detail\":\"내부 사유\"}")
                                .contentType(MediaType.APPLICATION_JSON));
    }

    private void assertFailed(RecognitionFailure expected) {
        assertThat(recognizer.recognize(PHOTO, PhotoFormat.JPEG)).isEqualTo(new Failed(expected));
        server.verify();
    }

    private static AiProperties properties(String baseUrl, Duration readTimeout) {
        return new AiProperties(baseUrl, Duration.ofSeconds(1), readTimeout);
    }
}
