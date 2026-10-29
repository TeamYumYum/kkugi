package com.ssafy.kkugi.global.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/** 요청을 처리하는 동안 MDC {@code synthetic}에 인공 요청 여부를 둔다. JSON 로그가 MDC를 최상위 필드로 내보낸다. */
public class SyntheticTrafficMdcFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        MDC.put(SyntheticTraffic.KEY, String.valueOf(SyntheticTraffic.isSynthetic(request)));
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(SyntheticTraffic.KEY);
        }
    }
}
