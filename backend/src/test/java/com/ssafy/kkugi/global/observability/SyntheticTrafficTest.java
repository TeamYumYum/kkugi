package com.ssafy.kkugi.global.observability;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

// 플랜 T1~T3. 헤더 값이 정확히 1일 때만 인공 요청이다.
class SyntheticTrafficTest {

    @Test
    void headerAbsentIsNotSynthetic() {
        assertThat(SyntheticTraffic.isSynthetic(new MockHttpServletRequest())).isFalse();
    }

    @Test
    void markerValueIsSynthetic() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(SyntheticTraffic.HEADER, "1");

        assertThat(SyntheticTraffic.isSynthetic(request)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "0", "2", " 1", ""})
    void otherValuesAreNotSynthetic(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(SyntheticTraffic.HEADER, value);

        assertThat(SyntheticTraffic.isSynthetic(request)).isFalse();
    }
}
