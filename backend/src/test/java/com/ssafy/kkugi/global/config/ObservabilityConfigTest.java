package com.ssafy.kkugi.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.global.observability.SyntheticTraffic;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.DelegatingFilterProxyRegistrationBean;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 관측 설정(observability.yml)을 실제 서버로 확인한다. 관리 포트는 무작위로 따로 띄운다(운영 값은 8081).
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
@ExtendWith(OutputCaptureExtension.class)
class ObservabilityConfigTest {

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @LocalServerPort private int serverPort;
    @LocalManagementPort private int managementPort;
    @Autowired private ApplicationContext context;

    @Test
    void leakDetectionEnabled() {
        DataSource dataSource = context.getBean(DataSource.class);

        assertThat(dataSource).isInstanceOf(HikariDataSource.class);
        assertThat(((HikariDataSource) dataSource).getLeakDetectionThreshold()).isEqualTo(2000);
    }

    @Test
    void prometheusEndpointExposed() throws Exception {
        get(serverPort, "/v3/api-docs");

        HttpResponse<String> response = get(managementPort, "/actuator/prometheus");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("http_server_requests_seconds_bucket")
                .contains("hikaricp_connections")
                .contains("jvm_memory_used_bytes")
                // 공통 태그(플랜 결정6)
                .containsPattern("jvm_memory_used_bytes\\{[^}]*application=\"kkugi-backend\"")
                .containsPattern("jvm_memory_used_bytes\\{[^}]*service=\"kkugi-backend\"")
                .containsPattern("jvm_memory_used_bytes\\{[^}]*env=\"[^\"]+\"")
                .containsPattern("jvm_memory_used_bytes\\{[^}]*version=\"[^\"]+\"");
    }

    @Test
    void onlyHealthAndPrometheusExposed() throws Exception {
        assertThat(get(managementPort, "/actuator/health").statusCode()).isEqualTo(200);
        assertThat(get(managementPort, "/actuator/env").statusCode()).isEqualTo(404);
        assertThat(get(managementPort, "/actuator/beans").statusCode()).isEqualTo(404);
        // 업무 포트에는 actuator가 없다(nginx /api/ 프록시로 닿지 않게)
        assertThat(get(serverPort, "/actuator/prometheus").statusCode()).isEqualTo(404);
    }

    @Test
    void logIsJsonWithCommonFields(CapturedOutput output) {
        Logger log = LoggerFactory.getLogger(ObservabilityConfigTest.class);
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";

        MDC.put("trace_id", traceId);
        try {
            log.info("observability log check");
        } finally {
            MDC.remove("trace_id");
        }

        List<String> lines = output.getOut().lines().filter(line -> !line.isBlank()).toList();
        assertThat(lines).isNotEmpty();
        JsonNode checked = null;
        for (String line : lines) {
            JsonNode node = JSON.readTree(line);
            if ("observability log check".equals(node.path("message").asString())) {
                checked = node;
            }
        }
        assertThat(checked).as("검사용 로그 줄").isNotNull();
        assertThat(checked.path("@timestamp").asString()).isNotBlank();
        assertThat(checked.path("level").asString()).isEqualTo("INFO");
        assertThat(checked.path("service").asString()).isEqualTo("kkugi-backend");
        assertThat(checked.path("env").asString()).isNotBlank();
        assertThat(checked.path("version").asString()).isNotBlank();
        assertThat(checked.path("trace_id").asString()).isEqualTo(traceId);
    }

    // 플랜 T7. 헤더 값에 따라 같은 경로의 지표가 synthetic="true"와 "false"로 나뉜다
    @Test
    void httpMetricsTaggedBySyntheticHeader() throws Exception {
        get(serverPort, "/v3/api-docs", SyntheticTraffic.MARKER);
        get(serverPort, "/v3/api-docs");

        String body = get(managementPort, "/actuator/prometheus").body();

        assertThat(body)
                .containsPattern(
                        "http_server_requests_seconds_count\\{[^}]*synthetic=\"true\"[^}]*uri=\"/v3/api-docs\"")
                .containsPattern(
                        "http_server_requests_seconds_count\\{[^}]*synthetic=\"false\"[^}]*uri=\"/v3/api-docs\"");
    }

    // 플랜 T8. 요청 처리 중 남은 로그 줄에 synthetic 필드가 들어간다(LogProbe가 로그를 남긴다)
    @Test
    void requestLogCarriesSyntheticField(CapturedOutput output) throws Exception {
        get(serverPort, "/v3/api-docs", SyntheticTraffic.MARKER);

        JsonNode probe = null;
        for (String line : output.getOut().lines().filter(line -> !line.isBlank()).toList()) {
            JsonNode node = JSON.readTree(line);
            if (LogProbe.MESSAGE.equals(node.path("message").asString())) {
                probe = node;
            }
        }
        assertThat(probe).as("요청 중 남은 로그 줄").isNotNull();
        assertThat(probe.path("synthetic").asString()).isEqualTo("true");
    }

    // 플랜 T10. MDC 필터가 보안 필터 체인보다 먼저 돌아야 인증 실패 로그에도 synthetic 필드가 남는다
    @Test
    void mdcFilterRunsBeforeSecurityFilterChain() {
        int mdcOrder =
                context.getBean("syntheticTrafficMdcFilter", FilterRegistrationBean.class)
                        .getOrder();
        int securityOrder =
                context.getBean(
                                "securityFilterChainRegistration",
                                DelegatingFilterProxyRegistrationBean.class)
                        .getOrder();

        assertThat(mdcOrder).isLessThan(securityOrder);
    }

    // 테스트 application.yml이 main 파일을 가리므로, 운영 배선(import·관리 포트)은 main 파일을 직접 읽어 확인한다
    @Test
    @SuppressWarnings("unchecked")
    void mainApplicationYmlWiresObservability() throws Exception {
        Map<String, Object> main;
        try (var reader = Files.newBufferedReader(Path.of("src/main/resources/application.yml"))) {
            main = new Yaml().load(reader);
        }
        Map<String, Object> spring = (Map<String, Object>) main.get("spring");
        Map<String, Object> config = (Map<String, Object>) spring.get("config");
        Map<String, Object> management = (Map<String, Object>) main.get("management");
        Map<String, Object> server = (Map<String, Object>) management.get("server");

        assertThat(String.valueOf(config.get("import"))).contains("classpath:observability.yml");
        assertThat(server.get("port")).isEqualTo(8081);
    }

    private static HttpResponse<String> get(int port, String path) throws Exception {
        HttpRequest request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> get(int port, String path, String syntheticHeader)
            throws Exception {
        HttpRequest request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header(SyntheticTraffic.HEADER, syntheticHeader)
                        .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }

    // 인증 없이 부를 수 있고 요청 중에 늘 로그를 남기는 업무 경로가 없어서(GlobalExceptionHandler는 처리되지 않은 예외에서만 남긴다),
    // MDC 필터보다 안쪽에서 한 줄 남기는 필터를 둔다
    @TestConfiguration
    static class LogProbe {

        static final String MESSAGE = "synthetic log probe";

        @Bean
        FilterRegistrationBean<jakarta.servlet.Filter> logProbeFilter() {
            Logger log = LoggerFactory.getLogger(LogProbe.class);
            FilterRegistrationBean<jakarta.servlet.Filter> registration =
                    new FilterRegistrationBean<>(
                            (request, response, chain) -> {
                                if ("/v3/api-docs"
                                        .equals(((HttpServletRequest) request).getRequestURI())) {
                                    log.info(MESSAGE);
                                }
                                chain.doFilter(request, response);
                            });
            registration.setOrder(Ordered.LOWEST_PRECEDENCE);
            return registration;
        }
    }
}
