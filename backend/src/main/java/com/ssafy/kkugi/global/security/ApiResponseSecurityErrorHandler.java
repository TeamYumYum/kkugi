package com.ssafy.kkugi.global.security;

import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 보안 필터 단계의 401·403을 {@code GlobalExceptionHandler}와 같은 {@link ApiResponse} 모양으로 쓴다(API 규약 5장). 이
 * 단계는 DispatcherServlet보다 앞이라 {@code @RestControllerAdvice}가 닿지 않는다.
 *
 * <p>토큰이 없거나 유효하지 않으면 401 {@code UNAUTHORIZED}, 인증은 됐지만 역할이 모자라면 403 {@code FORBIDDEN}이다. 실패 이유는
 * 응답에 싣지 않는다. 메서드 보안({@code @PreAuthorize})의 403은 컨트롤러 안에서 던져지므로 {@code GlobalExceptionHandler}가
 * 낸다.
 */
@Component
@RequiredArgsConstructor
public class ApiResponseSecurityErrorHandler
        implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final JsonMapper jsonMapper;

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException)
            throws IOException {
        write(response, ErrorCode.UNAUTHORIZED);
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException)
            throws IOException {
        write(response, ErrorCode.FORBIDDEN);
    }

    private void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        response.setStatus(errorCode.getStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(jsonMapper.writeValueAsString(ApiResponse.error(errorCode)));
    }
}
