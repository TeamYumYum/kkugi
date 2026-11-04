package com.ssafy.kkugi.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.context.Scope;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
class ExemplarConfigTest {

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String SPAN_ID = "00f067aa0ba902b7";
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Autowired private MeterRegistry registry;
    @Autowired private io.prometheus.metrics.tracer.common.SpanContext prometheusSpanContext;
    @LocalManagementPort private int managementPort;

    @Test
    void sampledCurrentSpanProducesExemplar() throws Exception {
        // HTTP 요청 스레드는 현재 span을 받지 않는다. 타이머 기록을 같은 스레드에서 수행한다.
        try (Scope ignored = span(TraceFlags.getSampled()).makeCurrent()) {
            assertThat(prometheusSpanContext.getCurrentTraceId()).isEqualTo(TRACE_ID);
            assertThat(prometheusSpanContext.getCurrentSpanId()).isEqualTo(SPAN_ID);
            assertThat(prometheusSpanContext.isCurrentSpanSampled()).isTrue();
            record("/exemplar-sampled");
        }

        HttpResponse<String> response = scrape();
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElseThrow())
                .startsWith("application/openmetrics-text");
        assertThat(
                        response.body()
                                .lines()
                                .filter(
                                        line ->
                                                line.startsWith(
                                                        "http_server_requests_seconds_bucket{"))
                                .filter(line -> line.contains("uri=\"/exemplar-sampled\"")))
                .anySatisfy(
                        line ->
                                assertThat(line)
                                        .contains("# {")
                                        .contains("trace_id=\"" + TRACE_ID + "\"")
                                        .contains("span_id=\"" + SPAN_ID + "\""));
    }

    @Test
    void absentCurrentSpanDoesNotProduceExemplar() throws Exception {
        try (Scope ignored = Span.getInvalid().makeCurrent()) {
            assertThat(prometheusSpanContext.getCurrentTraceId()).isNull();
            assertThat(prometheusSpanContext.getCurrentSpanId()).isNull();
            assertThat(prometheusSpanContext.isCurrentSpanSampled()).isFalse();
            record("/exemplar-absent");
        }
        assertNoExemplar("/exemplar-absent");
    }

    @Test
    void unsampledValidSpanDoesNotProduceExemplar() throws Exception {
        try (Scope ignored = span(TraceFlags.getDefault()).makeCurrent()) {
            assertThat(prometheusSpanContext.getCurrentTraceId()).isEqualTo(TRACE_ID);
            assertThat(prometheusSpanContext.getCurrentSpanId()).isEqualTo(SPAN_ID);
            assertThat(prometheusSpanContext.isCurrentSpanSampled()).isFalse();
            prometheusSpanContext.markCurrentSpanAsExemplar();
            assertThat(Span.current().getSpanContext().isSampled()).isFalse();
            record("/exemplar-unsampled");
        }
        assertNoExemplar("/exemplar-unsampled");
    }

    private static Span span(TraceFlags flags) {
        return Span.wrap(SpanContext.create(TRACE_ID, SPAN_ID, flags, TraceState.getDefault()));
    }

    private void record(String uri) {
        registry.timer("http.server.requests", "method", "GET", "uri", uri, "status", "200")
                .record(Duration.ofMillis(350));
    }

    private void assertNoExemplar(String uri) throws Exception {
        HttpResponse<String> response = scrape();
        assertThat(response.statusCode()).isEqualTo(200);
        var buckets =
                response.body()
                        .lines()
                        .filter(line -> line.startsWith("http_server_requests_seconds_bucket{"))
                        .filter(line -> line.contains("uri=\"" + uri + "\""))
                        .toList();
        assertThat(buckets).isNotEmpty().allSatisfy(line -> assertThat(line).doesNotContain("# {"));
    }

    private HttpResponse<String> scrape() throws Exception {
        HttpRequest request =
                HttpRequest.newBuilder(
                                URI.create(
                                        "http://localhost:"
                                                + managementPort
                                                + "/actuator/prometheus"))
                        .header("Accept", "application/openmetrics-text; version=1.0.0")
                        .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
