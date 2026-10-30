package com.ssafy.kkugi.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.properties.PhotoStorageProperties;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkClientException;

// 플랜 T1~T4. S3 저장과 GET presigned URL 발급(S15P31E101-387). S3는 로컬 HTTP 스텁으로 대신한다.
class S3MealPhotoStorageTest {

    private static final String KEY =
            "meal-photos/2026/10/0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90.jpeg";
    private static final byte[] PHOTO = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};
    private static final AwsCredentialsProvider CREDENTIALS =
            StaticCredentialsProvider.create(
                    AwsBasicCredentials.create("test-access-key", "test-secret-key"));

    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    // T1
    @Test
    void storePutsObjectWithContentType() throws IOException {
        AtomicReference<String> method = new AtomicReference<>();
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<String> contentType = new AtomicReference<>();
        AtomicReference<String> cacheControl = new AtomicReference<>();
        AtomicReference<byte[]> body = new AtomicReference<>();
        AtomicReference<String> decodedLength = new AtomicReference<>();
        URI endpoint =
                start(
                        200,
                        exchange -> {
                            method.set(exchange.getRequestMethod());
                            path.set(exchange.getRequestURI().getPath());
                            contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
                            cacheControl.set(
                                    exchange.getRequestHeaders().getFirst("Cache-Control"));
                            decodedLength.set(
                                    exchange.getRequestHeaders()
                                            .getFirst("x-amz-decoded-content-length"));
                            body.set(exchange.getRequestBody().readAllBytes());
                        });

        storage(endpoint, CREDENTIALS).store(KEY, PHOTO, PhotoFormat.JPEG);

        assertThat(method.get()).isEqualTo("PUT");
        assertThat(path.get()).isEqualTo("/kkugi-storage/" + KEY);
        assertThat(contentType.get()).isEqualTo("image/jpeg");
        assertThat(cacheControl.get()).isEqualTo("private, no-store");
        // HTTP 주소에서는 SDK가 본문을 청크 서명 형식으로 보내므로 원래 길이와 바이트가 들어 있는지 본다
        assertThat(decodedLength.get()).isEqualTo(String.valueOf(PHOTO.length));
        assertThat(body.get()).containsSubsequence(PHOTO);
    }

    // T2
    @Test
    void storeFailureThrowsStorageUnavailable() throws IOException {
        URI failing = start(500, exchange -> exchange.getRequestBody().readAllBytes());
        S3MealPhotoStorage failingStorage = storage(failing, CREDENTIALS);

        assertThatThrownBy(() -> failingStorage.store(KEY, PHOTO, PhotoFormat.JPEG))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.MEAL_PHOTO_STORAGE_UNAVAILABLE);

        S3MealPhotoStorage refused =
                storage(URI.create("http://127.0.0.1:" + freePort()), CREDENTIALS);
        assertThatThrownBy(() -> refused.store(KEY, PHOTO, PhotoFormat.JPEG))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.MEAL_PHOTO_STORAGE_UNAVAILABLE);
    }

    // T3
    @Test
    void presignedGetUrlExpiresAfterTtl() {
        S3MealPhotoStorage storage =
                new S3MealPhotoStorage(properties(null, Duration.ofMinutes(10)), CREDENTIALS);

        URI url = URI.create(storage.readUrl(KEY));

        assertThat(url.getScheme()).isEqualTo("https");
        assertThat(url.getHost()).isEqualTo("kkugi-storage.s3.ap-northeast-2.amazonaws.com");
        assertThat(url.getPath()).isEqualTo("/" + KEY);
        assertThat(url.getQuery())
                .contains("X-Amz-Expires=600")
                .contains("X-Amz-Algorithm=AWS4-HMAC-SHA256")
                .contains("X-Amz-Signature=")
                .doesNotContain("test-secret-key");
    }

    // T4
    @Test
    void missingCredentialsFailsStartup() {
        AwsCredentialsProvider empty =
                () -> {
                    throw SdkClientException.create("자격 증명 없음");
                };

        assertThatThrownBy(
                        () ->
                                new S3MealPhotoStorage(
                                        properties(null, Duration.ofMinutes(10)), empty))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AWS_ACCESS_KEY_ID");
    }

    private S3MealPhotoStorage storage(URI endpoint, AwsCredentialsProvider credentials) {
        return new S3MealPhotoStorage(properties(endpoint, Duration.ofMinutes(10)), credentials);
    }

    private static PhotoStorageProperties properties(URI endpoint, Duration ttl) {
        return new PhotoStorageProperties(
                PhotoStorageProperties.Type.S3,
                ttl,
                new PhotoStorageProperties.S3(
                        "kkugi-storage", "ap-northeast-2", Duration.ofSeconds(2), endpoint),
                new PhotoStorageProperties.Local(null, "http://localhost"));
    }

    private URI start(int status, ExchangeHandler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    handler.handle(exchange);
                    exchange.sendResponseHeaders(status, -1);
                    exchange.close();
                });
        server.start();
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @FunctionalInterface
    private interface ExchangeHandler {
        void handle(com.sun.net.httpserver.HttpExchange exchange) throws IOException;
    }
}
