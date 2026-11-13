package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.NutritionChatGateway;
import com.ssafy.kkugi.global.response.ApiResponse;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import tools.jackson.databind.json.JsonMapper;

/** Owns one Servlet async exchange; no dispatch, eager 200 or unverified bytes. */
final class NutritionChatStream implements NutritionChatGateway.Sink, AsyncListener {
    private final AsyncContext async;
    private final HttpServletResponse response;
    private final JsonMapper json;
    private final AtomicReference<NutritionChatGateway.Call> call = new AtomicReference<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean cancellationIssued = new AtomicBoolean();
    private volatile boolean started;

    NutritionChatStream(AsyncContext async, HttpServletResponse response, JsonMapper json) {
        this.async = async;
        this.response = response;
        this.json = json;
        async.addListener(this);
    }

    void start(
            java.util.function.Function<NutritionChatGateway.Sink, NutritionChatGateway.Call>
                    open) {
        try {
            var running = open.apply(this);
            call.set(running);
            if (closed.get()) cancel();
            running.completion().whenComplete((ok, failure) -> finish(failure));
        } catch (RuntimeException e) {
            finish(e);
        }
    }

    @Override
    public void write(byte[] verifiedFrame) throws IOException {
        if (closed.get()) throw new IOException("chat closed");
        if (!started) {
            response.setStatus(200);
            response.setContentType("text/event-stream");
            response.setCharacterEncoding("UTF-8");
            started = true;
        }
        response.getOutputStream().write(verifiedFrame);
        response.flushBuffer();
    }

    private void finish(Throwable failure) {
        if (!closed.compareAndSet(false, true)) return;
        // Own the terminal state before cancellation can synchronously complete the call.
        cancel();
        while ((failure instanceof java.util.concurrent.CompletionException
                        || failure instanceof java.util.concurrent.ExecutionException)
                && failure.getCause() != null) failure = failure.getCause();
        try {
            if (failure != null && !started && !response.isCommitted()) {
                String code =
                        failure instanceof NutritionChatGateway.Failure f
                                ? f.code
                                : "STREAM_INTERRUPTED";
                int status =
                        switch (code) {
                            case "INVALID_INPUT", "INPUT_LIMIT_EXCEEDED" -> 400;
                            case "RAG_NOT_READY" -> 503;
                            case "CHAT_TIMEOUT" -> 504;
                            case "INTERNAL_ERROR" -> 500;
                            default -> 502;
                        };
                // Only stable codes and a fixed public message cross the internal boundary.
                if (!java.util.Set.of(
                                "INVALID_INPUT",
                                "INPUT_LIMIT_EXCEEDED",
                                "RAG_NOT_READY",
                                "CHAT_TIMEOUT",
                                "INTERNAL_ERROR",
                                "GENERATION_FAILED",
                                "ANSWER_VALIDATION_FAILED",
                                "STREAM_INTERRUPTED")
                        .contains(code)) code = "STREAM_INTERRUPTED";
                response.setStatus(status);
                response.setContentType("application/json");
                response.setCharacterEncoding("UTF-8");
                response.getOutputStream()
                        .write(
                                json.writeValueAsBytes(
                                        ApiResponse.error(
                                                code, "답변을 완료하지 못했어요. 잠시 뒤 다시 질문해 주세요.")));
            }
        } catch (IOException | RuntimeException ignored) {
            // The downstream may already have disconnected.
        } finally {
            complete();
        }
    }

    @Override
    public void abort() {
        if (!closed.compareAndSet(false, true)) return;
        cancel();
        // complete is intentionally outside the write path's locks; it releases blocked I/O.
        complete();
    }

    private void cancel() {
        var running = call.get();
        if (running != null && cancellationIssued.compareAndSet(false, true)) running.close();
    }

    private void complete() {
        try {
            async.complete();
        } catch (IllegalStateException ignored) {
        }
    }

    @Override
    public void onComplete(AsyncEvent event) {
        closed.set(true);
        cancel();
    }

    @Override
    public void onTimeout(AsyncEvent event) {
        finish(new NutritionChatGateway.Failure("CHAT_TIMEOUT"));
    }

    @Override
    public void onError(AsyncEvent event) {
        abort();
    }

    @Override
    public void onStartAsync(AsyncEvent event) {
        abort();
    }
}
