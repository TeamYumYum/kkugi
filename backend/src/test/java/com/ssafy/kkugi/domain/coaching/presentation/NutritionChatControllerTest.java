package com.ssafy.kkugi.domain.coaching.presentation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.coaching.application.NutritionChatGateway;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.*;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class NutritionChatControllerTest {
    @LocalServerPort int port;
    @Autowired JwtTokenService tokens;
    @MockitoBean NutritionChatGateway gateway;
    @MockitoBean MemberOnboardingStatus onboarding;
    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    final BlockingQueue<NutritionChatGateway.Sink> sinks = new LinkedBlockingQueue<>();
    CompletableFuture<Void> completion;
    AtomicBoolean cancelled;
    String token;

    @BeforeEach
    void setUp() {
        when(onboarding.isOnboarded(anyLong())).thenReturn(true);
        token =
                tokens.createAccessToken(
                        new AuthenticatedMember(990_623L, MemberRole.USER),
                        UUID.randomUUID().toString());
        completion = new CompletableFuture<>();
        cancelled = new AtomicBoolean();
        sinks.clear();
        when(gateway.relay(anyString(), any()))
                .thenAnswer(
                        args -> {
                            sinks.add(args.getArgument(1));
                            return new NutritionChatGateway.Call() {
                                public CompletionStage<Void> completion() {
                                    return completion.minimalCompletionStage();
                                }

                                public void close() {
                                    cancelled.set(true);
                                }
                            };
                        });
    }

    HttpRequest request(String body, boolean authenticated) {
        return request("v1", body, authenticated);
    }

    HttpRequest request(String version, String body, boolean authenticated) {
        var b =
                HttpRequest.newBuilder(
                                URI.create(
                                        "http://127.0.0.1:"
                                                + port
                                                + "/api/"
                                                + version
                                                + "/coaching/chat/stream"))
                        .timeout(Duration.ofSeconds(8))
                        .header("Content-Type", "application/json")
                        .header("Accept", "text/event-stream");
        if (authenticated) b.header("Authorization", "Bearer " + token);
        return b.POST(HttpRequest.BodyPublishers.ofString(body)).build();
    }

    @Test
    void authentication() throws Exception {
        assertEquals(
                401,
                http.send(
                                request("{\"question\":\"영양 질문\"}", false),
                                HttpResponse.BodyHandlers.ofString())
                        .statusCode());
        verifyNoInteractions(gateway);
    }

    @Test
    void onboardingRequired() throws Exception {
        when(onboarding.isOnboarded(anyLong())).thenReturn(false);
        assertEquals(
                403,
                http.send(
                                request("{\"question\":\"영양 질문\"}", true),
                                HttpResponse.BodyHandlers.ofString())
                        .statusCode());
        verifyNoInteractions(gateway);
    }

    @Test
    void input() throws Exception {
        for (String q : new String[] {"", "  ", "가".repeat(1001)}) {
            var response =
                    http.send(
                            request("{\"question\":\"" + q + "\"}", true),
                            HttpResponse.BodyHandlers.ofString());
            assertEquals(400, response.statusCode());
        }
        verifyNoInteractions(gateway);
    }

    @Test
    void personalChatRequiresOnboardedMember() throws Exception {
        when(onboarding.isOnboarded(990_623L)).thenReturn(false);
        String body = "{\"question\":\"질문\"}";
        assertEquals(
                401,
                http.send(request("v2", body, false), HttpResponse.BodyHandlers.ofString())
                        .statusCode());
        assertEquals(
                403,
                http.send(request("v2", body, true), HttpResponse.BodyHandlers.ofString())
                        .statusCode());
        verifyNoInteractions(gateway);
    }

    @Test
    void personalChatRejectsMalformedAndUntrustedFields() throws Exception {
        for (String body :
                java.util.List.of(
                        "{\"question\":\"q\",\"memberId\":1}",
                        "{\"question\":true}",
                        "{\"question\":\"q\",\"question\":\"x\"}",
                        "{\"question\":\"q\",\"previousQuestion\":null,\"previousQuestion\":null}",
                        "{\"previousQuestion\":\"x\"}",
                        "{\"question\":\"q\",\"previousQuestion\":\"  \"}",
                        "{\"question\":\"q\",\"previousQuestion\":\"" + "가".repeat(1001) + "\"}")) {
            assertEquals(
                    400,
                    http.send(request("v2", body, true), HttpResponse.BodyHandlers.ofString())
                            .statusCode());
        }
        verifyNoInteractions(gateway);
    }

    @Test
    void personalChatUsesTokenMemberAndOptionalPreviousQuestion() throws Exception {
        when(gateway.relayPersonal(anyLong(), anyString(), nullable(String.class), any()))
                .thenAnswer(
                        args -> {
                            NutritionChatGateway.Sink sink = args.getArgument(3);
                            sink.write(
                                    "event: done\ndata: {}\n\n".getBytes(StandardCharsets.UTF_8));
                            var call = mock(NutritionChatGateway.Call.class);
                            when(call.completion())
                                    .thenReturn(CompletableFuture.completedFuture(null));
                            return call;
                        });
        for (String extra :
                java.util.List.of(
                        "", ",\"previousQuestion\":null", ",\"previousQuestion\":\"  지난 질문  \"")) {
            var response =
                    http.send(
                            request("v2", "{\"question\":\"  지금  \"" + extra + "}", true),
                            HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
        }
        verify(gateway, times(2)).relayPersonal(eq(990_623L), eq("지금"), isNull(), any());
        verify(gateway).relayPersonal(eq(990_623L), eq("지금"), eq("지난 질문"), any());
    }

    @Test
    void streaming() throws Exception {
        var pending =
                http.sendAsync(
                        request("{\"question\":\"  영양 질문  \"}", true),
                        HttpResponse.BodyHandlers.ofInputStream());
        var sink = sinks.poll(5, TimeUnit.SECONDS);
        assertNotNull(sink);
        assertFalse(pending.isDone(), "must not commit an eager HTTP 200");
        String claim =
                "event: claim\ndata: {\"messageId\":\"test\",\"seq\":1,\"text\":\"답변\",\"citations\":[]}\n\n";
        sink.write(claim.getBytes(StandardCharsets.UTF_8));
        var response = pending.get(5, TimeUnit.SECONDS);
        assertEquals(200, response.statusCode());
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
        assertEquals("no", response.headers().firstValue("X-Accel-Buffering").orElseThrow());
        assertArrayEquals(
                claim.getBytes(StandardCharsets.UTF_8),
                response.body().readNBytes(claim.getBytes(StandardCharsets.UTF_8).length));
        assertFalse(completion.isDone(), "claim reached the socket before completion");
        String done =
                "event: done\ndata: {\"messageId\":\"test\",\"status\":\"answered\",\"claimCount\":1}\n\n";
        sink.write(done.getBytes(StandardCharsets.UTF_8));
        completion.complete(null);
        assertEquals(done, new String(response.body().readAllBytes(), StandardCharsets.UTF_8));
        response.body().close();
        verify(gateway).relay(eq("영양 질문"), any());
    }

    @Test
    void failureBeforeFirstFrame() throws Exception {
        var pending =
                http.sendAsync(
                        request("{\"question\":\"영양 질문\"}", true),
                        HttpResponse.BodyHandlers.ofString());
        assertNotNull(sinks.poll(5, TimeUnit.SECONDS));
        completion.completeExceptionally(new NutritionChatGateway.Failure("RAG_NOT_READY"));
        var response = pending.get(5, TimeUnit.SECONDS);
        assertEquals(503, response.statusCode());
        assertTrue(
                response.headers()
                        .firstValue("Content-Type")
                        .orElseThrow()
                        .contains("application/json"));
        assertTrue(response.body().contains("RAG_NOT_READY"));
    }

    @Test
    void partialFailureStaysSse() throws Exception {
        var pending =
                http.sendAsync(
                        request("{\"question\":\"영양 질문\"}", true),
                        HttpResponse.BodyHandlers.ofInputStream());
        var sink = sinks.poll(5, TimeUnit.SECONDS);
        assertNotNull(sink);
        sink.write("event: claim\ndata: {}\n\n".getBytes(StandardCharsets.UTF_8));
        sink.write(
                "event: error\ndata: {\"code\":\"CHAT_TIMEOUT\"}\n\n"
                        .getBytes(StandardCharsets.UTF_8));
        completion.completeExceptionally(new NutritionChatGateway.Failure("CHAT_TIMEOUT"));
        var response = pending.get(5, TimeUnit.SECONDS);
        assertEquals(200, response.statusCode());
        var body = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(body.contains("event: error"));
        assertFalse(body.contains("\"success\""));
        response.body().close();
    }

    @Test
    void failureMessagesDoNotExposeInternals() throws Exception {
        var pending =
                http.sendAsync(
                        request("{\"question\":\"영양 질문\"}", true),
                        HttpResponse.BodyHandlers.ofString());
        assertNotNull(sinks.poll(5, TimeUnit.SECONDS));
        completion.completeExceptionally(new RuntimeException("private-provider-key-and-question"));
        var response = pending.get(5, TimeUnit.SECONDS);
        assertEquals(502, response.statusCode());
        assertFalse(response.body().contains("private-provider"));
        assertTrue(response.body().contains("STREAM_INTERRUPTED"));
    }
}
