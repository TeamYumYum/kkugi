package com.ssafy.kkugi.infrastructure.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.domain.meal.model.RegionBox;
import com.ssafy.kkugi.global.properties.AiProperties;
import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * FastAPI {@code POST /ai/vision}(계약 {@code ai/app/schemas/vision.py})으로 사진을 인식한다.
 *
 * <p>시간 초과, 연결 실패, FastAPI의 오류 응답, 해석할 수 없는 응답은 모두 실패 결과로 바꾼다. FastAPI의 오류 본문({@code detail})은 밖으로
 * 내보내지 않는다(API 규약 12장). 응답 타임아웃이 지나면 응답을 읽지 않으므로 늦게 온 결과는 반영되지 않는다(Q-MEAL-18).
 *
 * <p>{@code kkugi.ai.vision.fake.enabled=true}이면 등록되지 않고 {@link FakeFoodPhotoRecognizer}가 대신한다.
 */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "kkugi.ai.vision.fake.enabled",
        havingValue = "false",
        matchIfMissing = true)
public class VisionFoodPhotoRecognizer implements FoodPhotoRecognizer {

    static final String PATH = "/ai/vision";

    /**
     * 한 번에 받는 후보 수. 지금 모델은 사진 전체를 한 음식으로 분류하므로 후보는 그 음식의 대안이고, 회원이 2·3순위를 고를 수 있게 3개를
     * 받는다(Q-MEAL-01, S15P31E101-660).
     */
    static final int MAX_CANDIDATES = 3;

    /** 한 사진에서 받는 영역 수 상한. 도메인({@code MealPhotoRecognition.MAX_REGIONS})과 같다. */
    static final int MAX_REGIONS = MealPhotoRecognition.MAX_REGIONS;

    private final RestClient client;
    private final boolean detectEnabled;

    @Autowired
    public VisionFoodPhotoRecognizer(AiProperties properties) {
        this(RestClient.builder().requestFactory(requestFactory(properties)), properties);
    }

    /** 테스트가 {@code MockRestServiceServer}를 묶은 빌더를 넣는다. */
    VisionFoodPhotoRecognizer(RestClient.Builder builder, AiProperties properties) {
        this.client = builder.baseUrl(properties.baseUrl()).build();
        this.detectEnabled = properties.visionDetectEnabled();
    }

    @Override
    public Result recognize(byte[] photo, PhotoFormat format) {
        VisionResponse response;
        try {
            response =
                    client.post()
                            .uri(PATH)
                            .contentType(MediaType.MULTIPART_FORM_DATA)
                            .body(multipart(photo, format))
                            .retrieve()
                            .body(VisionResponse.class);
        } catch (HttpStatusCodeException e) {
            return failed(failureOf(e.getStatusCode().value()), "HTTP " + e.getStatusCode());
        } catch (ResourceAccessException e) {
            boolean timeout = isReadTimeout(e);
            return failed(
                    timeout ? RecognitionFailure.TIMEOUT : RecognitionFailure.UNAVAILABLE,
                    e.getClass().getSimpleName());
        } catch (RestClientException e) {
            return failed(RecognitionFailure.INVALID_RESPONSE, e.getClass().getSimpleName());
        }
        return toResult(response);
    }

    private MultiValueMap<String, HttpEntity<?>> multipart(byte[] photo, PhotoFormat format) {
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        builder.part("image", new ByteArrayResource(photo))
                .filename("meal." + format.name().toLowerCase(Locale.ROOT))
                .contentType(MediaType.parseMediaType(format.getMediaType()));
        builder.part("top_k", String.valueOf(MAX_CANDIDATES));
        if (detectEnabled) {
            builder.part("detect", "true");
        }
        return builder.build();
    }

    private static Result toResult(VisionResponse response) {
        if (response == null || response.model() == null) {
            return failed(RecognitionFailure.INVALID_RESPONSE, "빈 응답");
        }
        VisionModel model = response.model();
        List<RecognizedRegion> regions;
        if (response.regions() == null || response.regions().isEmpty()) {
            // regions가 없으면 후보를 사진 전체 영역 하나로 묶는다(탐지를 모르는 옛 FastAPI 호환)
            if (response.candidates() == null) {
                return failed(RecognitionFailure.INVALID_RESPONSE, "빈 응답");
            }
            List<RecognizedFood> foods = toFoods(response.candidates());
            if (foods == null) {
                return failed(RecognitionFailure.INVALID_RESPONSE, "순위 없는 후보");
            }
            regions = List.of(RecognizedRegion.wholePhoto(foods));
        } else {
            regions = toRegions(response.regions());
            if (regions == null) {
                return failed(RecognitionFailure.INVALID_RESPONSE, "잘못된 영역");
            }
        }
        return new Recognized(model.name(), model.version(), model.stage(), regions);
    }

    /** 계약을 어기면 null이다. 영역 수 상한, 번호 연속, 상자 범위, 영역이 둘 이상일 때의 상자 유무를 본다. */
    private static List<RecognizedRegion> toRegions(List<VisionRegion> visionRegions) {
        if (visionRegions.size() > MAX_REGIONS) {
            return null;
        }
        List<VisionRegion> ordered = new ArrayList<>(visionRegions);
        if (ordered.contains(null) || ordered.stream().anyMatch(r -> r.regionNo() == null)) {
            return null;
        }
        ordered.sort(Comparator.comparingInt(VisionRegion::regionNo));
        List<RecognizedRegion> regions = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            VisionRegion region = ordered.get(i);
            if (region.regionNo() != i + 1 || region.candidates() == null) {
                return null;
            }
            Box box = toBox(region.box());
            if (region.box() != null && box == null) {
                return null;
            }
            if (box == null && ordered.size() > 1) {
                return null;
            }
            List<RecognizedFood> foods = toFoods(region.candidates());
            if (foods == null) {
                return null;
            }
            regions.add(new RecognizedRegion(region.regionNo(), box, foods));
        }
        return regions;
    }

    /** 상자가 없으면 null이고, 범위를 어기면 null이다. 호출자가 응답에 상자가 있었는지로 둘을 가른다. */
    private static Box toBox(VisionBox box) {
        if (box == null) {
            return null;
        }
        try {
            RegionBox.of(box.x(), box.y(), box.width(), box.height());
        } catch (IllegalArgumentException e) {
            return null;
        }
        return new Box(box.x(), box.y(), box.width(), box.height());
    }

    private static List<RecognizedFood> toFoods(List<VisionCandidate> candidates) {
        List<RecognizedFood> foods = new ArrayList<>();
        for (VisionCandidate candidate : candidates) {
            if (candidate == null || candidate.rank() == null) {
                return null;
            }
            foods.add(
                    new RecognizedFood(
                            candidate.rank(),
                            candidate.code(),
                            candidate.name(),
                            candidate.confidence()));
        }
        return foods;
    }

    private static RecognitionFailure failureOf(int status) {
        if (status == HttpStatus.SERVICE_UNAVAILABLE.value()) {
            return RecognitionFailure.UNAVAILABLE;
        }
        return status >= 400 && status < 500
                ? RecognitionFailure.REJECTED
                : RecognitionFailure.ERROR;
    }

    /** 응답을 기다리다 시간이 지났는지. 연결 단계의 시간 초과는 인식 서버에 닿지 않은 것으로 본다. */
    private static boolean isReadTimeout(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof HttpConnectTimeoutException) {
                return false;
            }
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                return true;
            }
        }
        return false;
    }

    private static Failed failed(RecognitionFailure reason, String detail) {
        // 사진과 FastAPI 오류 본문은 남기지 않는다. 원인을 나눌 수 있을 만큼만 남긴다
        log.warn("사진 인식 실패: {} ({})", reason, detail);
        return new Failed(reason);
    }

    private static ClientHttpRequestFactory requestFactory(AiProperties properties) {
        // FastAPI(uvicorn)는 HTTP/1.1로 부른다. 기본값 HTTP/2는 평문에서 업그레이드 헤더를 보낸다
        HttpClient httpClient =
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(properties.connectTimeout())
                        .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(properties.visionReadTimeout());
        // multipart 본문을 그대로 흘려보내면 Content-Length 없이 chunked로 나간다. 사진이 10MiB 이하라 버퍼링해 길이를 붙인다
        return new BufferingClientHttpRequestFactory(factory);
    }

    /** FastAPI {@code VisionResponse}. 모르는 필드는 무시한다. */
    record VisionResponse(
            VisionModel model, List<VisionCandidate> candidates, List<VisionRegion> regions) {}

    /** {@code detect=true}일 때 FastAPI가 더하는 영역. 상자가 없으면 사진 전체 영역이다. */
    record VisionRegion(
            @JsonProperty("region_no") Integer regionNo,
            VisionBox box,
            List<VisionCandidate> candidates) {}

    record VisionBox(BigDecimal x, BigDecimal y, BigDecimal width, BigDecimal height) {}

    record VisionModel(String name, String version, String stage) {}

    record VisionCandidate(Integer rank, String code, String name, BigDecimal confidence) {}
}
