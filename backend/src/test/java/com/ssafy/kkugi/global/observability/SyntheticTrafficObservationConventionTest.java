package com.ssafy.kkugi.global.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.common.KeyValue;
import io.micrometer.common.KeyValues;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

// 플랜 T4. synthetic 태그를 더하고 기본 태그는 그대로 둔다.
class SyntheticTrafficObservationConventionTest {

    private final SyntheticTrafficObservationConvention convention =
            new SyntheticTrafficObservationConvention();

    @Test
    void addsSyntheticKeyValue() {
        MockHttpServletRequest synthetic = new MockHttpServletRequest("GET", "/api/v1/foods");
        synthetic.addHeader(SyntheticTraffic.HEADER, "1");
        MockHttpServletRequest real = new MockHttpServletRequest("GET", "/api/v1/foods");

        Map<String, String> syntheticTags = tags(synthetic);
        Map<String, String> realTags = tags(real);

        assertThat(syntheticTags).containsEntry("synthetic", "true");
        assertThat(realTags).containsEntry("synthetic", "false");
        assertThat(realTags).containsKeys("uri", "method", "status", "outcome", "exception");
        assertThat(convention.getName()).isEqualTo("http.server.requests");
    }

    private Map<String, String> tags(MockHttpServletRequest request) {
        KeyValues values =
                convention.getLowCardinalityKeyValues(
                        new ServerRequestObservationContext(
                                request, new MockHttpServletResponse()));
        return StreamSupport.stream(values.spliterator(), false)
                .collect(Collectors.toMap(KeyValue::getKey, KeyValue::getValue));
    }
}
