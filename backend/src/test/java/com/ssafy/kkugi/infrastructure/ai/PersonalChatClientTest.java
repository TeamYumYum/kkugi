package com.ssafy.kkugi.infrastructure.ai;

import static org.junit.jupiter.api.Assertions.*;

import com.ssafy.kkugi.domain.coaching.application.PersonalChatContextService.Route;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Function;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class PersonalChatClientTest {
    HttpServer server;
    VerifiedChatClient client;
    final VerifiedChatClientTest.Collector sink = new VerifiedChatClientTest.Collector();
    final AtomicReference<JsonNode> questions = new AtomicReference<>();
    final AtomicReference<JsonNode> generation = new AtomicReference<>();
    final Map<String, String> ids = new ConcurrentHashMap<>();
    final Map<String, Long> budgets = new ConcurrentHashMap<>();
    static final String ROUTE =
            "{\"diet\":true,\"workout\":false,\"period\":\"today\",\"clarify\":false}";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        client = VerifiedChatClientTest.client(server.getAddress().getPort());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    void respond(HttpExchange ex, String media, String data) throws IOException {
        try (ex) {
            ex.getResponseHeaders().set("Content-Type", media);
            var bytes = data.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, bytes.length);
            ex.getResponseBody().write(bytes);
        }
    }

    String capture(HttpExchange ex, AtomicReference<JsonNode> target) throws IOException {
        var path = ex.getRequestURI().getPath();
        var id = ex.getRequestHeaders().getFirst("X-Request-Id");
        ids.put(path, id);
        budgets.put(path, Long.parseLong(ex.getRequestHeaders().getFirst("X-Request-Timeout-Ms")));
        target.set(ChatFrames.JSON.readTree(ex.getRequestBody().readAllBytes()));
        return id;
    }

    void upstream(String route, Function<String, String> frames) {
        server.createContext(
                "/ai/chat/v2/route",
                ex -> {
                    capture(ex, questions);
                    respond(ex, "application/json", route);
                });
        server.createContext(
                "/ai/chat/v2",
                ex -> respond(ex, "text/event-stream", frames.apply(capture(ex, generation))));
    }

    String answer(String id) {
        return "event: answer\ndata: {\"messageId\":\""
                + id
                + "\",\"seq\":1,\"text\":\"답변이에요.\",\"citations\":[]}\n\n";
    }

    String done(String id) {
        return "event: done\ndata: {\"messageId\":\""
                + id
                + "\",\"status\":\"answered\",\"claimCount\":1,\"clarification\":\"\",\"pipelineVersion\":\"v2\"}\n\n";
    }

    @Test
    void sendsOnlyQuestionsThenValidatedRouteAndSummaryWithSharedIdAndBudget() throws Exception {
        upstream(ROUTE, id -> answer(id) + done(id));
        var seen = new AtomicReference<Route>();
        var call =
                client.relayPersonal(
                        " 지금 ",
                        " 이전 ",
                        route -> {
                            seen.set(route);
                            return Map.of("remainingKcal", 450);
                        },
                        sink,
                        Duration.ofSeconds(3));
        call.completion().toCompletableFuture().get(4, TimeUnit.SECONDS);
        assertEquals(new Route(true, false, "today", false), seen.get());
        assertEquals(
                ChatFrames.JSON.readTree("{\"question\":\"지금\",\"previousQuestion\":\"이전\"}"),
                questions.get());
        assertEquals(
                ChatFrames.JSON.readTree(
                        "{\"question\":\"지금\",\"previousQuestion\":\"이전\",\"route\":"
                                + ROUTE
                                + ",\"context\":{\"remainingKcal\":450}}"),
                generation.get());
        assertEquals(1, new HashSet<>(ids.values()).size());
        assertTrue(budgets.get("/ai/chat/v2") <= budgets.get("/ai/chat/v2/route"));
        assertTrue(sink.take().startsWith("event: answer"));
        assertTrue(sink.take().startsWith("event: done"));
    }

    @Test
    void generalQuestionDoesNotFetchContextAndLeavesPreviousAbsent() throws Exception {
        upstream(ROUTE.replace("true", "false"), id -> answer(id) + done(id));
        var call =
                client.relayPersonal(
                        "질문",
                        null,
                        r -> {
                            throw new AssertionError();
                        },
                        sink,
                        Duration.ofSeconds(3));
        call.completion().toCompletableFuture().get(4, TimeUnit.SECONDS);
        assertEquals(ChatFrames.JSON.readTree("{\"question\":\"질문\"}"), questions.get());
        assertEquals(ChatFrames.JSON.readTree("{}"), generation.get().path("context"));
        assertFalse(generation.get().has("previousQuestion"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"diet\":\"false\",\"workout\":true,\"period\":\"today\",\"clarify\":false}",
                "{\"diet\":true,\"workout\":true,\"period\":\"unknown\",\"clarify\":false}",
                "{\"diet\":true,\"workout\":true,\"period\":\"today\",\"clarify\":false,\"memberId\":2}"
            })
    void invalidRouteCannotFetchMemberRecordsOrGenerate(String invalid) {
        upstream(invalid, id -> answer(id) + done(id));
        var call =
                client.relayPersonal(
                        "질문",
                        null,
                        r -> {
                            throw new AssertionError();
                        },
                        sink,
                        Duration.ofSeconds(2));
        var failure =
                assertThrows(
                        ExecutionException.class,
                        () -> call.completion().toCompletableFuture().get(3, TimeUnit.SECONDS));
        assertEquals("STREAM_INTERRUPTED", ((VerifiedChatClient.Failure) failure.getCause()).code);
        assertNull(generation.get());
        assertTrue(sink.frames.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"duplicate", "claim", "eof", "trailing", "wrongId"})
    void relaysOnlyValidPrefix(String fault) throws Exception {
        upstream(
                ROUTE,
                id ->
                        answer(id)
                                + switch (fault) {
                                    case "duplicate" -> answer(id) + done(id);
                                    case "claim" ->
                                            answer(id).replace("event: answer", "event: claim");
                                    case "trailing" -> done(id) + "x";
                                    case "wrongId" -> done("other");
                                    default -> "";
                                });
        var call = client.relayPersonal("질문", null, r -> Map.of(), sink, Duration.ofSeconds(2));
        assertThrows(
                ExecutionException.class,
                () -> call.completion().toCompletableFuture().get(3, TimeUnit.SECONDS));
        assertTrue(sink.take().startsWith("event: answer"));
        assertTrue(sink.take().contains("\"lastSeq\":1"));
        assertTrue(sink.frames.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void deadlineAndCancellationDuringContextPreventGeneration(boolean cancel) throws Exception {
        upstream(ROUTE, id -> answer(id) + done(id));
        var started = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var call =
                client.relayPersonal(
                        "질문",
                        null,
                        r -> {
                            started.countDown();
                            try {
                                release.await();
                            } catch (InterruptedException ex) {
                                interrupted.countDown();
                            }
                            return Map.of();
                        },
                        sink,
                        Duration.ofMillis(cancel ? 3000 : 750));
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS));
            if (cancel) call.close();
            var failure =
                    assertThrows(
                            ExecutionException.class,
                            () -> call.completion().toCompletableFuture().get(2, TimeUnit.SECONDS));
            if (cancel) assertInstanceOf(CancellationException.class, failure.getCause());
            else
                assertEquals(
                        "CHAT_TIMEOUT", ((VerifiedChatClient.Failure) failure.getCause()).code);
            assertTrue(interrupted.await(1, TimeUnit.SECONDS));
            assertNull(generation.get());
            assertTrue(sink.frames.isEmpty());
        } finally {
            release.countDown();
        }
    }

    @Test
    void personalCitationsBoundedAndUnique() throws IOException {
        for (int count : List.of(0, 1, 2, 3, 4)) {
            var refs = new ArrayList<Map<String, String>>();
            for (int i = 0; i < count; i++)
                refs.add(
                        Map.of(
                                "evidenceId",
                                "e" + i,
                                "documentId",
                                "d" + i,
                                "version",
                                "1",
                                "title",
                                "제목",
                                "sourceUrl",
                                "https://example.org",
                                "quote",
                                "근거"));
            var data = answer("id").replace("[]", ChatFrames.JSON.writeValueAsString(refs));
            var in = new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8));
            var frames = new ChatFrames("id", true);
            if (count > 3) assertThrows(IOException.class, () -> frames.read(in));
            else assertEquals("answer", frames.read(in).event());
            if (count == 1) {
                var duplicate =
                        answer("id")
                                .replace(
                                        "[]",
                                        ChatFrames.JSON.writeValueAsString(
                                                List.of(refs.getFirst(), refs.getFirst())));
                assertThrows(
                        IOException.class,
                        () ->
                                new ChatFrames("id", true)
                                        .read(
                                                new ByteArrayInputStream(
                                                        duplicate.getBytes(
                                                                StandardCharsets.UTF_8))));
            }
        }
    }
}
