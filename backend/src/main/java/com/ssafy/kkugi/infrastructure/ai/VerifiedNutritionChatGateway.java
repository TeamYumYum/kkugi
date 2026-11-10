package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.domain.coaching.application.NutritionChatGateway;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.springframework.stereotype.Component;

@Component
public final class VerifiedNutritionChatGateway implements NutritionChatGateway {
    private final VerifiedChatClient client;

    public VerifiedNutritionChatGateway(VerifiedChatClient client) {
        this.client = client;
    }

    @Override
    public Call relay(String question, Sink sink) {
        var upstream =
                client.relay(
                        question,
                        new VerifiedChatClient.Sink() {
                            @Override
                            public void write(byte[] frame) throws IOException {
                                sink.write(frame);
                            }

                            @Override
                            public void abort() {
                                sink.abort();
                            }
                        });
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
