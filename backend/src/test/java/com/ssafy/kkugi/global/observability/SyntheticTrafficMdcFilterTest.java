package com.ssafy.kkugi.global.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

// 플랜 T5·T6·T9. 요청 동안만 MDC에 두고, 체인이 실패해도 지운다.
class SyntheticTrafficMdcFilterTest {

    private final SyntheticTrafficMdcFilter filter = new SyntheticTrafficMdcFilter();

    @Test
    void putsAndClearsMdc() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(SyntheticTraffic.HEADER, "1");
        AtomicReference<String> seen = new AtomicReference<>();

        filter.doFilter(
                request,
                new MockHttpServletResponse(),
                (req, res) -> seen.set(MDC.get("synthetic")));

        assertThat(seen.get()).isEqualTo("true");
        assertThat(MDC.get("synthetic")).isNull();
    }

    @Test
    void realRequestPutsFalse() throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();

        filter.doFilter(
                new MockHttpServletRequest(),
                new MockHttpServletResponse(),
                (req, res) -> seen.set(MDC.get("synthetic")));

        assertThat(seen.get()).isEqualTo("false");
        assertThat(MDC.get("synthetic")).isNull();
    }

    @Test
    void clearsMdcWhenChainThrows() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThatThrownBy(
                        () ->
                                filter.doFilter(
                                        request,
                                        new MockHttpServletResponse(),
                                        (req, res) -> {
                                            throw new ServletException("chain failed");
                                        }))
                .isInstanceOf(ServletException.class);
        assertThat(MDC.get("synthetic")).isNull();
    }
}
