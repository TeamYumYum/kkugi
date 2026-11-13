package com.ssafy.kkugi.domain.coaching.application;

import java.io.IOException;
import java.util.concurrent.CompletionStage;

/** Verified, read-only nutrition answers. The caller owns the downstream connection. */
public interface NutritionChatGateway {
    interface Sink {
        void write(byte[] verifiedFrame) throws IOException;

        void abort();
    }

    interface Call extends AutoCloseable {
        CompletionStage<Void> completion();

        @Override
        void close();
    }

    final class Failure extends RuntimeException {
        public final String code;

        public Failure(String code) {
            super(code);
            this.code = code;
        }
    }

    Call relay(String question, Sink sink);

    Call relayPersonal(long memberId, String question, String previousQuestion, Sink sink);
}
