package com.ssafy.kkugi.domain.coaching.presentation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.coaching.application.NutritionChatGateway;
import jakarta.servlet.AsyncEvent;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import tools.jackson.databind.json.JsonMapper;

class NutritionChatStreamTest {
    MockHttpServletRequest request;
    MockHttpServletResponse response;
    MockAsyncContext async;
    NutritionChatStream stream;
    NutritionChatGateway gateway;
    NutritionChatGateway.Call call;
    CompletableFuture<Void> result;

    @BeforeEach
    void setup() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        async = new MockAsyncContext(request, response);
        stream = new NutritionChatStream(async, response, JsonMapper.builder().build());
        gateway = mock(NutritionChatGateway.class);
        call = mock(NutritionChatGateway.Call.class);
        result = new CompletableFuture<>();
        when(call.completion()).thenReturn(result.minimalCompletionStage());
        when(gateway.relay(anyString(), any())).thenReturn(call);
        stream.start(sink -> gateway.relay("질문", sink));
    }

    @Test
    void cancelOnServletDisconnect() throws Exception {
        stream.onError(new AsyncEvent(async));
        verify(call).close();
        assertThrows(IOException.class, () -> stream.write(new byte[] {1}));
        assertFalse(response.getContentAsString().contains("done"));
    }

    @Test
    void deadlineCancelsAndReturns504BeforeStart() throws Exception {
        doAnswer(
                        invocation -> {
                            result.completeExceptionally(
                                    new java.util.concurrent.CancellationException());
                            return null;
                        })
                .when(call)
                .close();
        stream.onTimeout(new AsyncEvent(async));
        verify(call).close();
        assertEquals(504, response.getStatus());
        assertTrue(response.getContentAsString().contains("CHAT_TIMEOUT"));
    }

    @Test
    void wrappedNotReadyKeeps503() throws Exception {
        result.completeExceptionally(new NutritionChatGateway.Failure("RAG_NOT_READY"));
        assertEquals(503, response.getStatus());
        assertTrue(response.getContentAsString().contains("RAG_NOT_READY"));
    }

    @Test
    void completedSocketCancelsPendingUpstream() {
        stream.onComplete(new AsyncEvent(async));
        verify(call).close();
    }
}
