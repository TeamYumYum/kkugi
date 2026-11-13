package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.domain.coaching.application.PersonalChatContextService.Route;
import com.ssafy.kkugi.global.properties.AiProperties;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/** Spring internal client. The consumer commits headers on its first complete frame. */
@Component
public final class VerifiedChatClient {
    public interface Sink {
        /** Write and flush exactly one complete UTF-8 SSE frame. */
        void write(byte[] frame) throws IOException;

        /** Unblock a pending downstream write and close a partial frame. Must be thread-safe. */
        void abort();
    }

    public static final class Failure extends IOException {
        public final int status;
        public final String code;

        Failure(int status, String code) {
            super(code);
            this.status = status;
            this.code = code;
        }
    }

    public interface Call extends AutoCloseable {
        CompletionStage<Void> completion();

        /** Bind to downstream disconnect, including while waiting for upstream headers. */
        @Override
        void close();
    }

    private final HttpClient client;
    private final URI endpoint;

    public VerifiedChatClient(AiProperties properties) {
        var connect =
                properties.connectTimeout().compareTo(Duration.ofSeconds(2)) < 0
                        ? properties.connectTimeout()
                        : Duration.ofSeconds(2);
        client =
                HttpClient.newBuilder()
                        .connectTimeout(connect)
                        .version(HttpClient.Version.HTTP_1_1)
                        .build();
        endpoint = URI.create(properties.baseUrl()).resolve("/ai/chat");
    }

    public Call relay(String question, Sink sink) {
        return relay(question, sink, Duration.ofSeconds(120));
    }

    Call relay(String question, Sink sink, Duration budget) {
        return start(question, null, null, sink, budget);
    }

    Call relayPersonal(
            String question,
            String previousQuestion,
            Function<Route, Map<String, Object>> summarize,
            Sink sink,
            Duration budget) {
        return start(
                question,
                previousQuestion,
                java.util.Objects.requireNonNull(summarize),
                sink,
                budget);
    }

    private Call start(
            String question,
            String previousQuestion,
            Function<Route, Map<String, Object>> summarize,
            Sink sink,
            Duration budget) {
        var call = new Exchange(sink, System.nanoTime() + budget.toNanos(), summarize);
        call.start(question, previousQuestion);
        return call;
    }

    private final class Exchange implements Call {
        final Function<Route, Map<String, Object>> summarize;
        final Sink sink;
        final long deadline;
        final CompletableFuture<Void> result = new CompletableFuture<>();
        final AtomicReference<InputStream> body = new AtomicReference<>();
        final AtomicBoolean expired = new AtomicBoolean();
        final AtomicBoolean cancelled = new AtomicBoolean();
        final AtomicBoolean writing = new AtomicBoolean();
        final ChatFrames frames;
        final String id = UUID.randomUUID().toString();
        Thread worker;
        Thread timer;

        Exchange(Sink sink, long deadline, Function<Route, Map<String, Object>> summarize) {
            this.sink = sink;
            this.deadline = deadline;
            this.summarize = summarize;
            frames = new ChatFrames(id, summarize != null);
        }

        long remaining() {
            return deadline - System.nanoTime();
        }

        void start(String question, String previousQuestion) {
            worker = Thread.ofVirtual().unstarted(() -> run(question, previousQuestion));
            timer =
                    Thread.ofVirtual()
                            .unstarted(
                                    () -> {
                                        try {
                                            TimeUnit.NANOSECONDS.sleep(Math.max(0, remaining()));
                                            expired.set(true);
                                            interruptIo();
                                        } catch (InterruptedException ignored) {
                                            Thread.currentThread().interrupt();
                                        }
                                    });
            timer.start();
            worker.start();
        }

        public CompletionStage<Void> completion() {
            return result.minimalCompletionStage();
        }

        public void close() {
            if (result.isDone()) return;
            cancelled.set(true);
            interruptIo();
        }

        void interruptIo() {
            worker.interrupt();
            var stream = body.get();
            if (stream != null)
                try {
                    stream.close();
                } catch (IOException ignored) {
                }
            if (writing.get()) sink.abort();
        }

        void check() throws IOException {
            if (cancelled.get()) throw new CancellationException();
            if (expired.get() || remaining() <= 0) throw new HttpTimeoutException("deadline");
        }

        void write(ChatFrames.Frame frame) throws IOException {
            writing.set(true);
            try {
                check();
                sink.write(frame.bytes());
            } catch (IOException | RuntimeException e) {
                sink.abort();
                throw e;
            } finally {
                writing.set(false);
            }
        }

        private BufferedInputStream post(String path, Map<String, Object> payload, String accept)
                throws IOException, InterruptedException {
            check();
            long ms = Math.max(1, TimeUnit.NANOSECONDS.toMillis(remaining()));
            var request =
                    HttpRequest.newBuilder(endpoint.resolve(path))
                            .timeout(Duration.ofMillis(ms))
                            .header("Content-Type", "application/json")
                            .header("Accept", accept)
                            .header("X-Request-Id", id)
                            .header("X-Request-Timeout-Ms", Long.toString(ms))
                            .POST(
                                    HttpRequest.BodyPublishers.ofString(
                                            ChatFrames.JSON.writeValueAsString(payload)))
                            .build();
            var upstream = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            var in = new BufferedInputStream(upstream.body());
            body.set(in);
            try {
                check();
                String media =
                        upstream.headers()
                                .firstValue("Content-Type")
                                .orElse("")
                                .split(";", 2)[0]
                                .trim();
                if (upstream.statusCode() != 200) {
                    if (!media.equalsIgnoreCase("application/json")) throw new IOException();
                    byte[] raw = in.readNBytes(4097);
                    if (raw.length > 4096) throw new IOException();
                    var obj = ChatFrames.JSON.readTree(raw);
                    var code = ChatFrames.text(obj, "code", 64);
                    if (ChatFrames.STATUS.getOrDefault(code, -1) != upstream.statusCode())
                        throw new IOException();
                    // Spring chose the internal headers and media types.
                    int status = upstream.statusCode();
                    if (status < 500 && !code.equals("INPUT_LIMIT_EXCEEDED"))
                        throw new Failure(502, "STREAM_INTERRUPTED");
                    throw new Failure(status == 422 ? 400 : status, code);
                }
                if (!media.equalsIgnoreCase(accept))
                    throw new IOException("invalid chat media type");
                return in;
            } catch (IOException | RuntimeException failure) {
                in.close();
                throw failure;
            }
        }

        private Route classify(Map<String, Object> questions)
                throws IOException, InterruptedException {
            try (var in = post("/ai/chat/v2/route", questions, "application/json")) {
                byte[] raw = in.readNBytes(4097);
                if (raw.length > 4096) throw new IOException("route size");
                var obj =
                        ChatFrames.JSON.readTree(
                                StandardCharsets.UTF_8
                                        .newDecoder()
                                        .decode(ByteBuffer.wrap(raw))
                                        .toString());
                if (obj == null
                        || !obj.isObject()
                        || obj.size() != 4
                        || !obj.path("diet").isBoolean()
                        || !obj.path("workout").isBoolean()
                        || !obj.path("clarify").isBoolean())
                    throw new IOException("invalid chat route");
                return new Route(
                        obj.path("diet").asBoolean(),
                        obj.path("workout").asBoolean(),
                        ChatFrames.text(obj, "period", 16),
                        obj.path("clarify").asBoolean());
            }
        }

        private Map<String, Object> context(Route route) throws Exception {
            if (route.clarify() || (!route.diet() && !route.workout())) return Map.of();
            // JDBC reads may outlive interruption. Never hold the response or start generation past
            // the deadline.
            var task = new FutureTask<>(() -> summarize.apply(route));
            check();
            Thread.ofVirtual().start(task);
            try {
                return task.get(Math.max(0, remaining()), TimeUnit.NANOSECONDS);
            } finally {
                task.cancel(true);
            }
        }

        private String checkedQuestion(String question) throws Failure {
            if (question != null) question = question.replaceAll("(?U)^\\s+|\\s+$", "");
            if (question == null
                    || question.isEmpty()
                    || question.codePointCount(0, question.length()) > 1000)
                throw new Failure(400, "INVALID_INPUT");
            return question;
        }

        void run(String question, String previousQuestion) {
            boolean downstreamFailed = false;
            try {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("question", checkedQuestion(question));
                if (previousQuestion != null)
                    payload.put("previousQuestion", checkedQuestion(previousQuestion));
                if (summarize != null) {
                    var route = classify(payload);
                    check();
                    payload.put("route", route);
                    payload.put("context", context(route));
                }
                try (var in =
                        post(
                                summarize == null ? "/ai/chat" : "/ai/chat/v2",
                                payload,
                                "text/event-stream")) {
                    while (true) {
                        check();
                        var frame = frames.read(in);
                        check();
                        if (frame.terminal()) {
                            // Claims stream immediately; a final event commits only at verified
                            // EOF.
                            if (in.read() != -1) throw new IOException("trailing chat data");
                            check();
                        }
                        try {
                            write(frame);
                        } catch (Exception ex) {
                            downstreamFailed = true;
                            throw ex;
                        }
                        if (frame.terminal()) break;
                        frames.seq++;
                    }
                }
                result.complete(null);
            } catch (Exception ex) {
                Thread.interrupted();
                if (cancelled.get()) {
                    result.cancel(false);
                    return;
                }
                Failure failure =
                        expired.get() || remaining() <= 0 || ex instanceof HttpTimeoutException
                                ? new Failure(504, "CHAT_TIMEOUT")
                                : ex instanceof Failure f
                                        ? f
                                        : new Failure(502, "STREAM_INTERRUPTED");
                if (!downstreamFailed && frames.seq > 0) {
                    // A best-effort terminal must itself stay bounded if the sink stops draining.
                    var guard =
                            Thread.ofVirtual()
                                    .start(
                                            () -> {
                                                try {
                                                    Thread.sleep(50);
                                                    sink.abort();
                                                } catch (InterruptedException ignored) {
                                                }
                                            });
                    try {
                        if (!cancelled.get()) sink.write(frames.error(failure.code).bytes());
                    } catch (IOException | RuntimeException ignored) {
                        try {
                            sink.abort();
                        } catch (RuntimeException alreadyClosed) {
                        }
                    } finally {
                        guard.interrupt();
                    }
                }
                result.completeExceptionally(failure);
            } finally {
                body.set(null);
                timer.interrupt();
            }
        }
    }
}
