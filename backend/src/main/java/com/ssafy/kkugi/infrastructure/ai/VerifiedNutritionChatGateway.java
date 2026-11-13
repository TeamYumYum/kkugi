package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.domain.coaching.application.NutritionChatGateway;
import com.ssafy.kkugi.domain.coaching.application.PersonalChatContextService;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.springframework.stereotype.Component;

@Component
public final class VerifiedNutritionChatGateway implements NutritionChatGateway {
    private final VerifiedChatClient client;

    private final PersonalChatContextService contexts;

    public VerifiedNutritionChatGateway(
            VerifiedChatClient client, PersonalChatContextService contexts) {
        this.contexts = contexts;
        this.client = client;
    }

    @Override
    public Call relay(String question, Sink sink) {
        return adapt(client.relay(question, adapt(sink)));
    }

    @Override
    public Call relayPersonal(long memberId, String question, String previousQuestion, Sink sink) {
        return adapt(
                client.relayPersonal(
                        question,
                        previousQuestion,
                        route -> contexts.summarize(memberId, route),
                        adapt(sink),
                        Duration.ofSeconds(120)));
    }

    private static VerifiedChatClient.Sink adapt(Sink sink) {
        return new VerifiedChatClient.Sink() {
            @Override
            public void write(byte[] frame) throws IOException {
                sink.write(frame);
            }

            @Override
            public void abort() {
                sink.abort();
            }
        };
    }

    private static Call adapt(VerifiedChatClient.Call upstream) {
        var result = new CompletableFuture<Void>();
        upstream.completion()
                .whenComplete(
                        (ok, error) -> {
                            while ((error instanceof java.util.concurrent.CompletionException
                                            || error
                                                    instanceof
                                                    java.util.concurrent.ExecutionException)
                                    && error.getCause() != null) error = error.getCause();
                            if (error == null) result.complete(null);
                            else
                                result.completeExceptionally(
                                        new Failure(
                                                error instanceof VerifiedChatClient.Failure f
                                                        ? f.code
                                                        : "STREAM_INTERRUPTED"));
                        });
        return new Call() {
            @Override
            public CompletionStage<Void> completion() {
                return result.minimalCompletionStage();
            }

            @Override
            public void close() {
                upstream.close();
            }
        };
    }
}
