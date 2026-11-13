package com.ssafy.kkugi.infrastructure.ai;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.coaching.application.NutritionChatGateway;
import java.util.concurrent.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class VerifiedNutritionChatGatewayTest {
    @ParameterizedTest
    @CsvSource({"503,RAG_NOT_READY", "504,CHAT_TIMEOUT", "502,ANSWER_VALIDATION_FAILED"})
    void wrappedUpstreamFailureKeepsCode(int status, String code) {
        var client = mock(VerifiedChatClient.class);
        var upstream = mock(VerifiedChatClient.Call.class);
        var result = new CompletableFuture<Void>();
        when(upstream.completion()).thenReturn(result.minimalCompletionStage());
        when(client.relay(anyString(), any())).thenReturn(upstream);
        var call =
                new VerifiedNutritionChatGateway(
                                client,
                                mock(
                                        com.ssafy.kkugi.domain.coaching.application
                                                .PersonalChatContextService.class))
                        .relay("질문", mock(NutritionChatGateway.Sink.class));
        result.completeExceptionally(new VerifiedChatClient.Failure(status, code));
        var error =
                assertThrows(
                        CompletionException.class,
                        () -> call.completion().toCompletableFuture().join());
        assertInstanceOf(NutritionChatGateway.Failure.class, error.getCause());
        assertEquals(code, ((NutritionChatGateway.Failure) error.getCause()).code);
        call.close();
        verify(upstream).close();
    }
}
