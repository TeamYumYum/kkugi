package com.ssafy.kkugi.infrastructure.ai;

import static org.junit.jupiter.api.Assertions.*;

import com.ssafy.kkugi.global.properties.AiProperties;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

class VerifiedChatClientTest {
    static VerifiedChatClient client(int port) {
        return new VerifiedChatClient(
                new AiProperties(
                        "http://127.0.0.1:" + port, Duration.ofSeconds(2), Duration.ofSeconds(10)));
    }

    static final class Collector implements VerifiedChatClient.Sink {
        final BlockingQueue<String> frames = new LinkedBlockingQueue<>();

        public void write(byte[] frame) {
            frames.add(new String(frame, StandardCharsets.UTF_8));
        }

        public void abort() {}

        String take() throws InterruptedException {
            var data = frames.poll(10, TimeUnit.SECONDS);
            assertNotNull(data);
            return data;
        }
    }

    private static String claim(String id, int seq) {
        return "event: claim\ndata: "
                + ChatFrames.JSON.writeValueAsString(
                        Map.of(
                                "messageId",
                                id,
                                "seq",
                                seq,
                                "text",
                                "검증한 설명",
                                "citations",
                                List.of(
                                        Map.of(
                                                "evidenceId",
                                                "ev",
                                                "documentId",
                                                "doc",
                                                "version",
                                                "v",
                                                "sourceUrl",
                                                "https://example.org",
                                                "title",
                                                "제목",
                                                "quote",
                                                "근거"))))
                + "\n\n";
    }

    private static Map<String, String> ref(String quote) {
        return Map.of(
                "evidenceId",
                "ev",
                "documentId",
                "doc",
                "version",
                "v",
                "sourceUrl",
                "https://example.org",
                "title",
                "제목",
                "quote",
                quote);
    }

    private static String cited(String id, List<Map<String, String>> refs) {
        return "event: claim\ndata: "
                + ChatFrames.JSON.writeValueAsString(
                        Map.of("messageId", id, "seq", 1, "text", "검증한 설명", "citations", refs))
                + "\n\n";
    }

    @Test
    void sameSourceMaySupportDifferentQuotes() throws Exception {
        var frames = new ChatFrames("id");
        var frame =
                frames.read(
                        new ByteArrayInputStream(
                                cited("id", List.of(ref("첫째 적합한 발췌"), ref("둘째 적합한 발췌")))
                                        .getBytes(StandardCharsets.UTF_8)));
        assertEquals("claim", frame.event());
    }

    @Test
    void sameEvidenceIdWithConflictingSourceIdentityIsRejected() {
        var changed = new HashMap<>(ref("다른 발췌"));
        changed.put("documentId", "different-doc");
        assertThrows(
                IOException.class,
                () ->
                        new ChatFrames("id")
                                .read(
                                        new ByteArrayInputStream(
                                                cited("id", List.of(ref("첫째 발췌"), changed))
                                                        .getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void trailingDataNeverRelaysDone() throws Exception {
        for (byte[] tail :
                List.of(
                        "junk".getBytes(StandardCharsets.UTF_8),
                        "event: done\ndata: {}\n\n".getBytes(StandardCharsets.UTF_8),
                        new byte[] {(byte) 0xc3})) {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext(
                    "/ai/chat",
                    ex -> {
                        try (ex) {
                            String id = ex.getRequestHeaders().getFirst("X-Request-Id");
                            String done =
                                    "event: done\ndata: "
                                            + ChatFrames.JSON.writeValueAsString(
                                                    Map.of(
                                                            "messageId",
                                                            id,
                                                            "status",
                                                            "answered",
                                                            "claimCount",
                                                            1,
                                                            "clarification",
                                                            "",
                                                            "pipelineVersion",
                                                            "test-v1"))
                                            + "\n\n";
                            ex.getResponseHeaders().set("Content-Type", "text/event-stream");
                            ex.sendResponseHeaders(200, 0);
                            ex.getResponseBody()
                                    .write((claim(id, 1) + done).getBytes(StandardCharsets.UTF_8));
                            ex.getResponseBody().write(tail);
                        }
                    });
            server.start();
            try {
                var sink = new Collector();
                var call = client(server.getAddress().getPort()).relay("질문", sink);
                assertTrue(sink.take().startsWith("event: claim"));
                assertTrue(sink.take().startsWith("event: error"));
                var failure =
                        assertThrows(
                                ExecutionException.class,
                                () ->
                                        call.completion()
                                                .toCompletableFuture()
                                                .get(3, TimeUnit.SECONDS));
                assertEquals(
                        "STREAM_INTERRUPTED",
                        ((VerifiedChatClient.Failure) failure.getCause()).code);
                assertTrue(sink.frames.isEmpty());
            } finally {
                server.stop(0);
            }
        }
    }

    @Test
    void stalledErrorSinkIsAbortedWithinShortCleanupBudget() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var release = new CountDownLatch(1);
        var aborted = new CountDownLatch(1);
        var errorStart = new java.util.concurrent.atomic.AtomicLong();
        server.createContext(
                "/ai/chat",
                ex -> {
                    try (ex) {
                        ex.getResponseHeaders().set("Content-Type", "text/event-stream");
                        ex.sendResponseHeaders(200, 0);
                        ex.getResponseBody()
                                .write(
                                        claim(ex.getRequestHeaders().getFirst("X-Request-Id"), 1)
                                                .getBytes(StandardCharsets.UTF_8));
                        ex.getResponseBody().flush();
                        try {
                            release.await(3, TimeUnit.SECONDS);
                        } catch (InterruptedException ignored) {
                            Thread.currentThread().interrupt();
                        }
                    }
                });
        server.start();
        try {
            var call =
                    client(server.getAddress().getPort())
                            .relay(
                                    "질문",
                                    new VerifiedChatClient.Sink() {
                                        public void write(byte[] frame) throws IOException {
                                            if (new String(frame, StandardCharsets.UTF_8)
                                                    .startsWith("event: error")) {
                                                errorStart.set(System.nanoTime());
                                                try {
                                                    if (!aborted.await(2, TimeUnit.SECONDS))
                                                        throw new IOException();
                                                } catch (InterruptedException e) {
                                                    throw new IOException(e);
                                                }
                                            }
                                        }

                                        public void abort() {
                                            aborted.countDown();
                                        }
                                    },
                                    Duration.ofMillis(300));
            assertThrows(
                    ExecutionException.class,
                    () -> call.completion().toCompletableFuture().get(3, TimeUnit.SECONDS));
            assertTrue(errorStart.get() > 0);
            assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - errorStart.get()) < 750);
        } finally {
            release.countDown();
            server.stop(0);
        }
    }

    @Test
    void brokenStreamOnlyRelaysValidPrefix() throws Exception {
        for (String fault : List.of("wrongId", "skip", "eof", "invalidFirst", "partial")) {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            var calls = new java.util.concurrent.atomic.AtomicInteger();
            server.createContext(
                    "/ai/chat",
                    exchange -> {
                        calls.incrementAndGet();
                        try (exchange) {
                            String id = exchange.getRequestHeaders().getFirst("X-Request-Id");
                            UUID.fromString(id);
                            assertTrue(
                                    Long.parseLong(
                                                    exchange.getRequestHeaders()
                                                            .getFirst("X-Request-Timeout-Ms"))
                                            <= 120000);
                            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
                            exchange.sendResponseHeaders(200, 0);
                            String data =
                                    fault.equals("invalidFirst")
                                            ? "event: token\ndata: {}\n\n"
                                            : claim(id, 1);
                            data +=
                                    switch (fault) {
                                        case "wrongId" -> claim("bad", 2);
                                        case "skip" -> claim(id, 3);
                                        case "partial" -> "event: done\ndata: {";
                                        default -> "";
                                    };
                            exchange.getResponseBody().write(data.getBytes(StandardCharsets.UTF_8));
                        }
                    });
            server.start();
            try {
                var sink = new Collector();
                var call = client(server.getAddress().getPort()).relay("질문", sink);
                var error =
                        assertThrows(
                                ExecutionException.class,
                                () ->
                                        call.completion()
                                                .toCompletableFuture()
                                                .get(5, TimeUnit.SECONDS));
                assertEquals(
                        "STREAM_INTERRUPTED", ((VerifiedChatClient.Failure) error.getCause()).code);
                if (!fault.equals("invalidFirst")) {
                    assertTrue(sink.take().startsWith("event: claim"));
                    String terminal = sink.take();
                    assertTrue(
                            terminal.startsWith("event: error")
                                    && terminal.contains("\"lastSeq\":1"));
                }
                assertTrue(sink.frames.isEmpty());
                assertEquals(1, calls.get());
            } finally {
                server.stop(0);
            }
        }
    }

    @Test
    void failingTerminalSinkStillCompletes() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/ai/chat",
                ex -> {
                    try (ex) {
                        ex.getResponseHeaders().set("Content-Type", "text/event-stream");
                        ex.sendResponseHeaders(200, 0);
                        ex.getResponseBody()
                                .write(
                                        claim(ex.getRequestHeaders().getFirst("X-Request-Id"), 1)
                                                .getBytes(StandardCharsets.UTF_8));
                    }
                });
        server.start();
        try {
            var call =
                    client(server.getAddress().getPort())
                            .relay(
                                    "질문",
                                    new VerifiedChatClient.Sink() {
                                        public void write(byte[] frame) {
                                            if (new String(frame, StandardCharsets.UTF_8)
                                                    .startsWith("event: error"))
                                                throw new IllegalStateException();
                                        }

                                        public void abort() {
                                            throw new IllegalStateException();
                                        }
                                    });
            var ex =
                    assertThrows(
                            ExecutionException.class,
                            () -> call.completion().toCompletableFuture().get(3, TimeUnit.SECONDS));
            assertEquals("STREAM_INTERRUPTED", ((VerifiedChatClient.Failure) ex.getCause()).code);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void unicodeBlankRejectedBeforeTransport() {
        var call = client(1).relay("\u00a0", new Collector());
        var ex =
                assertThrows(
                        ExecutionException.class,
                        () -> call.completion().toCompletableFuture().get());
        assertEquals(400, ((VerifiedChatClient.Failure) ex.getCause()).status);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "S5_TEST_PYTHON", matches = ".+")
    void actualFastApiReleasesClaimBeforeSecondAndCancels(@TempDir Path tmp) throws Exception {
        var root = Path.of("..").toAbsolutePath().normalize();
        var pb =
                new ProcessBuilder(
                        System.getenv("S5_TEST_PYTHON"),
                        root.resolve("ai/tests/fixtures/s5_loopback.py").toString(),
                        tmp.toString());
        pb.environment().put("PYTHONPATH", root.resolve("ai").toString());
        pb.environment().put("CLAUDE_MOCK", "true");
        var process =
                pb.redirectErrorStream(true)
                        .redirectOutput(tmp.resolve("server.log").toFile())
                        .start();
        try {
            waitFor(tmp.resolve("port"), process, tmp);
            int port = Integer.parseInt(Files.readString(tmp.resolve("port")));
            var api = client(port);
            String q =
                    "한 영양표에 '1회 제공량' 열과 '포장 전체' 열이 있고 열량 숫자가 다릅니다. 서로 모순된 표시인가요? 어느 제목을 보고 읽어야 하나요?";
            var first = new Collector();
            var call = api.relay(q, first);
            String received = first.take();
            assertTrue(
                    received.startsWith("event: claim") && received.contains("\"citations\":[{"));
            assertFalse(call.completion().toCompletableFuture().isDone());
            Files.createFile(tmp.resolve("continue"));
            assertTrue(first.take().startsWith("event: claim"));
            assertTrue(first.take().startsWith("event: done"));
            call.completion().toCompletableFuture().get(5, TimeUnit.SECONDS);
            assertEquals(1, Files.readAllLines(tmp.resolve("generations")).size());
            assertEquals(1, Files.readAllLines(tmp.resolve("counts")).size());
            Files.delete(tmp.resolve("continue"));
            Files.delete(tmp.resolve("closed"));
            var second = new Collector();
            var stopped = api.relay(q, second);
            assertTrue(second.take().startsWith("event: claim"));
            stopped.close();
            waitFor(tmp.resolve("closed"), process, tmp);
            assertTrue(second.frames.isEmpty());
            assertEquals(2, Files.readAllLines(tmp.resolve("generations")).size());
            Files.delete(tmp.resolve("closed"));
            Files.createFile(tmp.resolve("block_first"));
            var silent = new Collector();
            var early = api.relay(q, silent);
            waitFor(tmp.resolve("first_waiting"), process, tmp);
            early.close();
            waitFor(tmp.resolve("closed"), process, tmp);
            assertTrue(silent.frames.isEmpty());
            Files.delete(tmp.resolve("block_first"));
            Files.delete(tmp.resolve("closed"));
            var slow = new Collector();
            var timed = api.relay(q, slow, Duration.ofSeconds(2));
            assertTrue(slow.take().startsWith("event: claim"));
            assertTrue(slow.take().contains("CHAT_TIMEOUT"));
            // Either side may observe the absolute deadline first.
            try {
                timed.completion().toCompletableFuture().get(3, TimeUnit.SECONDS);
            } catch (ExecutionException ex) {
                assertEquals("CHAT_TIMEOUT", ((VerifiedChatClient.Failure) ex.getCause()).code);
            }
            waitFor(tmp.resolve("closed"), process, tmp);
            assertTrue(slow.frames.isEmpty());
            assertEquals(4, Files.readAllLines(tmp.resolve("generations")).size());
            assertEquals(4, Files.readAllLines(tmp.resolve("counts")).size());
        } finally {
            process.destroyForcibly();
            process.waitFor(5, TimeUnit.SECONDS);
        }
    }

    static void waitFor(Path file, Process process, Path tmp) throws Exception {
        long until = System.nanoTime() + Duration.ofSeconds(12).toNanos();
        while (!Files.exists(file) && process.isAlive() && System.nanoTime() < until)
            Thread.sleep(20);
        assertTrue(
                Files.exists(file),
                () -> {
                    try {
                        return Files.readString(tmp.resolve("server.log"));
                    } catch (IOException ignored) {
                        return file.toString();
                    }
                });
    }
}
