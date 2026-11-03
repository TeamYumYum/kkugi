package com.ssafy.kkugi.infrastructure.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ssafy.kkugi.domain.coaching.application.LastMealSuggester;
import com.ssafy.kkugi.global.properties.AiProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
            WireResponse response =
                    client.post()
                            .uri("/ai/last-meal")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(WireRequest.from(request))
                            .retrieve()
                            .body(WireResponse.class);
            if (response == null
                    || response.foodId() == null
                    || response.foodId() <= 0
                    || response.grams() == null
                    || response.grams() < 1
                    || response.grams() > 5000
                    || response.reason() == null
                    || response.reason().isBlank()
                    || response.reason().length() > 200
                    || response.reason().codePoints().anyMatch(Character::isDigit)
                    || response.model() == null
                    || response.model().isBlank()) {
                return new Failed(Failure.INVALID_RESPONSE);
            }
            return new Suggested(
                    response.foodId(), response.grams(), response.reason(), response.model());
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
            @JsonProperty("kcal_min") int kcalMin,
            @JsonProperty("kcal_max") int kcalMax,
            @JsonProperty("health_goal") String healthGoal,
            List<WireCandidate> candidates) {
        static WireRequest from(Request request) {
            return new WireRequest(
                    request.deficientNutrients().stream().map(Enum::name).sorted().toList(),
                    request.kcalRange().lower().setScale(0, RoundingMode.CEILING).intValueExact(),
                    request.kcalRange().upper().setScale(0, RoundingMode.FLOOR).intValueExact(),
                    request.healthGoal().name(),
                    request.candidates().stream().map(WireCandidate::from).toList());
        }
    }

    record WireCandidate(
            @JsonProperty("food_id") long foodId,
            String name,
            @JsonProperty("kcal_per_100g") BigDecimal kcal,
            @JsonProperty("carbohydrate_g_per_100g") BigDecimal carbohydrate,
            @JsonProperty("protein_g_per_100g") BigDecimal protein,
            @JsonProperty("fat_g_per_100g") BigDecimal fat,
            @JsonProperty("serving_grams") Integer servingGrams) {
        static WireCandidate from(Candidate c) {
            return new WireCandidate(
                    c.foodId(),
                    c.name(),
                    c.kcalPer100g(),
                    c.carbohydrateGPer100g(),
                    c.proteinGPer100g(),
                    c.fatGPer100g(),
                    c.servingGrams());
        }
    }

    record WireResponse(
            @JsonProperty("food_id") Long foodId, Integer grams, String reason, String model) {}
}
