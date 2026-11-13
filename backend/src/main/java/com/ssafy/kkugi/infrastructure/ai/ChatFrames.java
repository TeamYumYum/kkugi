package com.ssafy.kkugi.infrastructure.ai;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Incremental validation state for exactly one upstream request. */
final class ChatFrames {
    static final JsonMapper JSON =
            JsonMapper.builder()
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build();
    static final Map<String, Integer> STATUS =
            Map.of(
                    "INVALID_JSON",
                    400,
                    "NOT_ACCEPTABLE",
                    406,
                    "UNSUPPORTED_MEDIA_TYPE",
                    415,
                    "INVALID_INPUT",
                    422,
                    "INPUT_LIMIT_EXCEEDED",
                    422,
                    "RAG_NOT_READY",
                    503,
                    "GENERATION_FAILED",
                    502,
                    "ANSWER_VALIDATION_FAILED",
                    502,
                    "CHAT_TIMEOUT",
                    504,
                    "INTERNAL_ERROR",
                    500);
    private static final Set<String> LATE =
            Set.of(
                    "RAG_NOT_READY",
                    "GENERATION_FAILED",
                    "ANSWER_VALIDATION_FAILED",
                    "CHAT_TIMEOUT",
                    "INTERNAL_ERROR");
    private final String id;
    private final boolean personal;
    private final Map<String, String> sources = new HashMap<>();
    int seq;

    ChatFrames(String id) {
        this(id, false);
    }

    ChatFrames(String id, boolean personal) {
        this.personal = personal;
        this.id = id;
    }

    record Frame(String event, String data) {
        boolean terminal() {
            return event.equals("done") || event.equals("error");
        }

        public byte[] bytes() {
            return ("event: " + event + "\ndata: " + data + "\n\n")
                    .getBytes(StandardCharsets.UTF_8);
        }
    }

    private static String line(InputStream in) throws IOException {
        var out = new ByteArrayOutputStream();
        while (out.size() <= 65536) {
            int b = in.read();
            require(b >= 0);
            if (b == '\n') {
                String s =
                        StandardCharsets.UTF_8
                                .newDecoder()
                                .decode(ByteBuffer.wrap(out.toByteArray()))
                                .toString();
                return s.endsWith("\r") ? s.substring(0, s.length() - 1) : s;
            }
            out.write(b);
        }
        throw new IOException("frame limit");
    }

    Frame read(InputStream in) throws IOException {
        String name = line(in), payload = line(in);
        require(name.startsWith("event: ") && payload.startsWith("data: ") && line(in).isEmpty());
        String event = name.substring(7), data = payload.substring(6);
        JsonNode obj = JSON.readTree(data);
        require(obj != null && obj.isObject() && text(obj, "messageId", 36).equals(id));
        switch (event) {
            case "claim", "answer" -> {
                require(event.equals(personal ? "answer" : "claim"));
                require(
                        obj.size() == 4
                                && seq < (personal ? 1 : 5)
                                && number(obj, "seq") == seq + 1);
                text(obj, "text", personal ? 16384 : 500);
                var refs = obj.path("citations");
                require(
                        refs.isArray()
                                && refs.size() >= (personal ? 0 : 1)
                                && refs.size() <= (personal ? 3 : 5));
                for (var ref : refs) {
                    require(ref.isObject() && ref.size() == 6);
                    var key = text(ref, "evidenceId", 256);
                    var source = URI.create(text(ref, "sourceUrl", 4096));
                    require("https".equals(source.getScheme()) && source.getHost() != null);
                    var identity =
                            JSON.writeValueAsString(
                                    java.util.List.of(
                                            text(ref, "documentId", 256),
                                            text(ref, "version", 256),
                                            text(ref, "title", 1024),
                                            source.toString()));
                    var old = sources.putIfAbsent(key, identity);
                    require(old == null || (!personal && old.equals(identity)));
                    text(ref, "quote", 4096);
                }
            }
            case "done" -> {
                require(obj.size() == 5 && number(obj, "claimCount") == seq);
                String status = text(obj, "status", 32);
                text(obj, "pipelineVersion", 256);
                if (status.equals("answered")) {
                    require(
                            seq > 0
                                    && obj.path("clarification").isString()
                                    && obj.path("clarification").asString().isEmpty());
                } else {
                    require(
                            seq == 0
                                    && Set.of("out_of_scope", "insufficient_evidence")
                                            .contains(status));
                    text(obj, "clarification", 500);
                }
            }
            case "error" -> {
                require(obj.size() == 4 && seq > 0 && number(obj, "lastSeq") == seq);
                String code = text(obj, "code", 64);
                require(LATE.contains(code));
                text(obj, "message", 500);
                return error(code);
            }
            default -> throw new IOException("unknown event");
        }
        return new Frame(event, data);
    }

    Frame error(String code) {
        return new Frame(
                "error",
                JSON.writeValueAsString(
                        Map.of(
                                "messageId",
                                id,
                                "lastSeq",
                                seq,
                                "code",
                                code,
                                "message",
                                "답변 전송이 중단되었습니다.")));
    }

    private static int number(JsonNode obj, String key) throws IOException {
        var n = obj.path(key);
        require(n.isIntegralNumber() && n.canConvertToInt());
        return n.intValue();
    }

    static String text(JsonNode obj, String key, int limit) throws IOException {
        var n = obj.path(key);
        require(n.isString());
        var s = n.asString();
        require(!s.isBlank() && s.codePointCount(0, s.length()) <= limit);
        return s;
    }

    private static void require(boolean condition) throws IOException {
        if (!condition) throw new IOException("invalid chat stream");
    }
}
