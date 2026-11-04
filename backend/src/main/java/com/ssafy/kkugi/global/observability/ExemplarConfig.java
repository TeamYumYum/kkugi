package com.ssafy.kkugi.global.observability;

import io.opentelemetry.api.trace.Span;
import io.prometheus.metrics.tracer.common.SpanContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ExemplarConfig {

    @Bean
    SpanContext prometheusSpanContext() {
        return new SpanContext() {
            @Override
            public String getCurrentTraceId() {
                var context = Span.current().getSpanContext();
                return context.isValid() ? context.getTraceId() : null;
            }

            @Override
            public String getCurrentSpanId() {
                var context = Span.current().getSpanContext();
                return context.isValid() ? context.getSpanId() : null;
            }

            @Override
            public boolean isCurrentSpanSampled() {
                var context = Span.current().getSpanContext();
                return context.isValid() && context.isSampled();
            }

            @Override
            public void markCurrentSpanAsExemplar() {
                // 표본 결정은 OTel Agent가 맡는다. exemplar 기록 때문에 span의 표본 여부를 바꾸지 않는다.
            }
        };
    }
}
