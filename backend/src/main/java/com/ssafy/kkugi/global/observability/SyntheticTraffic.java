package com.ssafy.kkugi.global.observability;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 인공 트래픽 표시(docs/operations/synthetic-traffic.md 5장). 발생기가 모든 요청에 헤더를 붙이고, backend는 지표 태그와 로그 필드로
 * 남긴다. 누구나 보낼 수 있는 표시일 뿐 보안 수단이 아니다.
 */
public final class SyntheticTraffic {

    public static final String HEADER = "X-Synthetic-Traffic";

    /** 이 값과 정확히 같을 때만 인공 요청이다. 헤더 값을 그대로 태그에 쓰면 시계열이 끝없이 늘어나므로 true·false로만 바꾼다. */
    public static final String MARKER = "1";

    /** 지표 태그 이름이자 MDC 키. */
    public static final String KEY = "synthetic";

    private SyntheticTraffic() {}

    public static boolean isSynthetic(HttpServletRequest request) {
        return MARKER.equals(request.getHeader(HEADER));
    }
}
