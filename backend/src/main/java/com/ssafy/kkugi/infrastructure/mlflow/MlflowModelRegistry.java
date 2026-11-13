package com.ssafy.kkugi.infrastructure.mlflow;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ssafy.kkugi.domain.admin.application.ModelRegistry;
import com.ssafy.kkugi.domain.admin.model.ModelStage;
import com.ssafy.kkugi.domain.admin.model.ModelVersionStatus;
import com.ssafy.kkugi.global.properties.MlflowProperties;
import java.net.http.HttpClient;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * MLflow 모델 레지스트리 REST 2.0 클라이언트(S15P31E101-655). 설정한 모델 하나만 다룬다.
 *
 * <p>연결 실패, 시간 초과, 오류 응답, 해석할 수 없는 응답은 모두 {@link ModelRegistry.UnavailableException}이다. MLflow 주소와
 * 오류 본문은 응답에 싣지 않고, 로그에는 상태와 예외 이름만 남긴다.
 */
@Slf4j
@Component
@EnableConfigurationProperties(MlflowProperties.class)
public class MlflowModelRegistry implements ModelRegistry {

    static final String SEARCH_PATH = "/api/2.0/mlflow/model-versions/search";
    static final String TRANSITION_PATH = "/api/2.0/mlflow/model-versions/transition-stage";
    static final String SET_TAG_PATH = "/api/2.0/mlflow/model-versions/set-tag";

    /** 한 번에 받는 버전 수. 모델 하나의 버전은 이보다 훨씬 적다 */
    static final int MAX_RESULTS = 1000;

    private final RestClient client;
    private final String modelName;

    @Autowired
    public MlflowModelRegistry(MlflowProperties properties) {
        this(RestClient.builder().requestFactory(requestFactory(properties)), properties);
    }

    /** 테스트가 {@code MockRestServiceServer}를 묶은 빌더를 넣는다. */
    MlflowModelRegistry(RestClient.Builder builder, MlflowProperties properties) {
        this.client = builder.baseUrl(properties.trackingUri()).build();
        this.modelName = properties.modelName();
    }

    @Override
    public String modelName() {
        return modelName;
    }

    @Override
    public List<ModelVersion> listVersions() {
        SearchResponse response =
                call(
                        "search",
                        () ->
                                client.get()
                                        .uri(
                                                uri ->
                                                        uri.path(SEARCH_PATH)
                                                                .queryParam("filter", "{filter}")
                                                                .queryParam(
                                                                        "max_results", MAX_RESULTS)
                                                                .build("name='" + modelName + "'"))
                                        .retrieve()
                                        .body(SearchResponse.class));
        if (response == null || response.modelVersions() == null) {
            // 버전이 하나도 없으면 MLflow는 빈 객체를 돌려준다
            return List.of();
        }
        try {
            return response.modelVersions().stream()
                    .filter(v -> modelName.equals(v.name()))
                    .map(MlflowModelRegistry::toModelVersion)
                    .toList();
        } catch (RuntimeException e) {
            log.warn("MLflow 응답 해석 실패: {}", e.getClass().getSimpleName());
            throw new UnavailableException();
        }
    }

    @Override
    public void promoteToProduction(String version) {
        call(
                "transition-stage",
                () ->
                        client.post()
                                .uri(TRANSITION_PATH)
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(
                                        Map.of(
                                                "name",
                                                modelName,
                                                "version",
                                                version,
                                                "stage",
                                                "Production",
                                                // 기존 Production을 보관한다. 빼면 두 버전이 함께 Production이 된다
                                                "archive_existing_versions",
                                                true))
                                .retrieve()
                                .toBodilessEntity());
    }

    @Override
    public void setTag(String version, String key, String value) {
        call(
                "set-tag",
                () ->
                        client.post()
                                .uri(SET_TAG_PATH)
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(
                                        Map.of(
                                                "name", modelName,
                                                "version", version,
                                                "key", key,
                                                "value", value))
                                .retrieve()
                                .toBodilessEntity());
    }

    private static <T> T call(String operation, java.util.function.Supplier<T> request) {
        try {
            return request.get();
        } catch (HttpStatusCodeException e) {
            log.warn("MLflow {} 실패: HTTP {}", operation, e.getStatusCode().value());
            throw new UnavailableException();
        } catch (RestClientException e) {
            log.warn("MLflow {} 실패: {}", operation, e.getClass().getSimpleName());
            throw new UnavailableException();
        }
    }

    private static ModelVersion toModelVersion(MlflowModelVersion v) {
        Long.parseLong(v.version()); // 정수가 아닌 버전은 해석 실패로 본다
        List<Tag> tags =
                v.tags() == null
                        ? List.of()
                        : v.tags().stream()
                                .map(t -> new Tag(t.key(), t.value()))
                                .sorted(Comparator.comparing(Tag::key))
                                .toList();
        return new ModelVersion(
                v.version(),
                stageOf(v.currentStage()),
                ModelVersionStatus.valueOf(v.status()),
                instantOf(v.creationTimestamp()),
                instantOf(v.lastUpdatedTimestamp()),
                blankToNull(v.runId()),
                blankToNull(v.description()),
                tags);
    }

    /** MLflow stage 이름(None, Staging, Production, Archived). 모르는 이름은 해석 실패다 */
    static ModelStage stageOf(String stage) {
        if (stage == null) {
            return ModelStage.NONE;
        }
        return ModelStage.valueOf(stage.toUpperCase(Locale.ROOT));
    }

    private static Instant instantOf(Long epochMillis) {
        return epochMillis == null ? null : Instant.ofEpochMilli(epochMillis);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static ClientHttpRequestFactory requestFactory(MlflowProperties properties) {
        // MLflow(uvicorn/gunicorn)는 HTTP/1.1로 부른다. 기본값 HTTP/2는 평문에서 업그레이드 헤더를 보낸다
        HttpClient httpClient =
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(properties.connectTimeout())
                        .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(properties.readTimeout());
        // 본문을 흘려보내면 Content-Length 없이 chunked로 나가고, MLflow는 그 본문을 비었다고 보고 400을 낸다(로컬 3.16.1 재현)
        return new BufferingClientHttpRequestFactory(factory);
    }

    /** {@code SearchModelVersions} 응답. 모르는 필드는 무시한다. */
    record SearchResponse(@JsonProperty("model_versions") List<MlflowModelVersion> modelVersions) {}

    record MlflowModelVersion(
            String name,
            String version,
            @JsonProperty("current_stage") String currentStage,
            String status,
            @JsonProperty("creation_timestamp") Long creationTimestamp,
            @JsonProperty("last_updated_timestamp") Long lastUpdatedTimestamp,
            @JsonProperty("run_id") String runId,
            String description,
            List<MlflowTag> tags) {}

    record MlflowTag(String key, String value) {}
}
