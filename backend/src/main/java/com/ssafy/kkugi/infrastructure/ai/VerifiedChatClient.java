package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.global.properties.AiProperties;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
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
        var call = new Exchange(sink, System.nanoTime() + budget.toNanos());
        call.start(question);
        return call;
    }

    private final class Exchange implements Call {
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

        Exchange(Sink sink, long deadline) {
            this.sink = sink;
            this.deadline = deadline;
            frames = new ChatFrames(id);
        }

        long remaining() {
            return deadline - System.nanoTime();
        }

        void start(String question) {
            worker = Thread.ofVirtual().unstarted(() -> run(question));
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

        void run(String question) {
            boolean downstreamFailed = false;
            try {
                check();
                if (question != null) question = question.replaceAll("(?U)^\\s+|\\s+$", "");
                if (question == null
                        || question.isEmpty()
                        || question.codePointCount(0, question.length()) > 1000)
                    throw new Failure(400, "INVALID_INPUT");
                long ms = Math.max(1, TimeUnit.NANOSECONDS.toMillis(remaining()));
                var request =
                        HttpRequest.newBuilder(endpoint)
                                .timeout(Duration.ofMillis(ms))
                                .header("Content-Type", "application/json")
                                .header("Accept", "text/event-stream")
                                .header("X-Request-Id", id)
                                .header("X-Request-Timeout-Ms", Long.toString(ms))
                                .POST(
                                        HttpRequest.BodyPublishers.ofString(
                                                ChatFrames.JSON.writeValueAsString(
                                                        Map.of("question", question))))
                                .build();
                var upstream = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (var in = new BufferedInputStream(upstream.body())) {
                    body.set(in);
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
                    if (!media.equalsIgnoreCase("text/event-stream")) throw new IOException();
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
