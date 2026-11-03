package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.domain.coaching.application.WeeklyReportCommentWriter;
import com.ssafy.kkugi.global.properties.AiProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * FastAPI {@code POST /ai/weekly-report/comment}(계약 {@code ai/app/schemas/weekly_report.py},
 * S15P31E101-459)로 주간 리포트 코멘트를 받는다(S15P31E101-460 D6).
 *
 * <p>시간 초과, 연결 실패, FastAPI의 오류 응답(숫자를 지우지 못한 502 포함), 해석할 수 없는 응답은 모두 {@link
 * WeeklyReportCommentWriter.CommentFailure}로 바꾼다. FastAPI의 오류 본문({@code detail})은 밖으로 내보내지 않는다(API
 * 규약 12장). 읽기 타임아웃은 {@code kkugi.ai.weekly-report-read-timeout}이고 기본 65초다. FastAPI가 숫자 위반 때
 * Claude(30초)를 한 번 더 부르므로 30초×2에 여유를 더했다(규약 12장, 리뷰 V6).
 */
@Component
public class WeeklyReportCommentClient implements WeeklyReportCommentWriter {

    static final String PATH = "/ai/weekly-report/comment";

    private final RestClient client;

    @Autowired
    public WeeklyReportCommentClient(
            AiProperties properties,
            @Value("${kkugi.ai.weekly-report-read-timeout:65s}") Duration readTimeout) {
        this(
                RestClient.builder().requestFactory(requestFactory(properties, readTimeout)),
                properties);
    }

    /** 테스트가 {@code MockRestServiceServer}를 묶은 빌더를 넣는다. */
    WeeklyReportCommentClient(RestClient.Builder builder, AiProperties properties) {
        this.client = builder.baseUrl(properties.baseUrl()).build();
    }

    @Override
    public String write(Request request) {
        CommentResponse response;
        try {
            response =
                    client.post()
                            .uri(PATH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(request)
                            .retrieve()
                            .body(CommentResponse.class);
        } catch (HttpStatusCodeException e) {
            throw new CommentFailure("HTTP " + e.getStatusCode().value());
        } catch (ResourceAccessException e) {
            throw new CommentFailure(e.getClass().getSimpleName());
        } catch (RestClientException e) {
            throw new CommentFailure(e.getClass().getSimpleName());
        }
        if (response == null || response.comment() == null || response.comment().isBlank()) {
            throw new CommentFailure("빈 응답");
        }
        return response.comment().strip();
    }

    private static JdkClientHttpRequestFactory requestFactory(
            AiProperties properties, Duration readTimeout) {
        // FastAPI(uvicorn)는 HTTP/1.1로 부른다. 기본값 HTTP/2는 평문에서 업그레이드 헤더를 보낸다
        HttpClient httpClient =
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(properties.connectTimeout())
                        .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(readTimeout);
        return factory;
    }

    record CommentResponse(String comment) {}
}
