package com.ssafy.kkugi.infrastructure.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ssafy.kkugi.domain.coaching.application.LastMealSuggester;
import com.ssafy.kkugi.global.properties.AiProperties;
import java.net.http.HttpClient;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** FastAPI 계약의 snake_case와 정수 경계를 지킨다. 오류 본문은 결과와 로그에 담지 않는다(S15P31E101-476 D6). */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "kkugi.ai.last-meal.fake.enabled",
        havingValue = "false",
        matchIfMissing = true)
public class FastApiLastMealSuggester implements LastMealSuggester {
    private final RestClient client;

    @Autowired
    public FastApiLastMealSuggester(AiProperties properties) {
        this(RestClient.builder().requestFactory(factory(properties)), properties);
    }

    FastApiLastMealSuggester(RestClient.Builder builder, AiProperties properties) {
        client = builder.baseUrl(properties.baseUrl()).build();
    }

    @Override
    public Result suggest(Request request) {
        try {
            tools.jackson.databind.JsonNode response =
                    client.post()
                            .uri("/ai/last-meal")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(WireRequest.from(request))
                            .retrieve()
                            .body(tools.jackson.databind.JsonNode.class);
            if (response == null
                    || !response.isObject()
                    || !response.has("option_id")
                    || !response.has("model")
                    || !response.get("model").isString()
                    || response.get("model").asString().isBlank()
                    || (!response.get("option_id").isNull()
                            && !response.get("option_id").isString()))
                return new Failed(Failure.INVALID_RESPONSE);
            String optionId =
                    response.get("option_id").isNull()
                            ? null
                            : response.get("option_id").asString();
            if (optionId != null
                    && request.options().stream().noneMatch(o -> o.optionId().equals(optionId)))
                return new Failed(Failure.INVALID_RESPONSE);
            return new Suggested(optionId, response.get("model").asString());
        } catch (HttpStatusCodeException e) {
            log.warn("Last meal AI failed. status={}", e.getStatusCode().value());
            return new Failed(Failure.UNAVAILABLE);
        } catch (RestClientException | IllegalArgumentException | ArithmeticException e) {
            log.warn("Last meal operation failed. cause={}", e.getClass().getSimpleName());
            return new Failed(Failure.UNAVAILABLE);
        }
    }

    private static JdkClientHttpRequestFactory factory(AiProperties properties) {
        HttpClient http =
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(properties.connectTimeout())
                        .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(properties.lastMealReadTimeout());
        return factory;
    }

    record WireRequest(
            @JsonProperty("deficient_nutrients") List<String> deficientNutrients,
            @JsonProperty("health_goal") String healthGoal,
            @JsonProperty("light_dinner") boolean lightDinner,
            List<WireOption> options) {
        static WireRequest from(Request request) {
            return new WireRequest(
                    request.deficientNutrients().stream().map(Enum::name).sorted().toList(),
                    request.healthGoal().name(),
                    request.lightDinner(),
                    request.options().stream()
                            .map(o -> new WireOption(o.optionId(), o.kcal(), o.foods()))
                            .toList());
        }
    }

    record WireOption(@JsonProperty("option_id") String optionId, int kcal, List<Food> foods) {}
}
