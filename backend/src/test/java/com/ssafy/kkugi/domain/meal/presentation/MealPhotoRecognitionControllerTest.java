package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Failed;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Recognized;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.RecognizedFood;
import com.ssafy.kkugi.domain.meal.model.ExifFixtures;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.domain.meal.model.PhotoGpsRemover;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 플랜 T12~T18. 사진 인식 API의 응답 형식(API 규약 4장), 업로드 오류(규약 3·5장, RFC 9110),
// 회원별 조회 제한(REQ-NF-02)과 사진 바이트 응답(플랜 D10). 인식 서버는 대역이다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MealPhotoRecognitionControllerTest {

    private static final String PATH = "/api/v1/food-recognitions";
    private static final long MEMBER = 1L;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired private MockMvc mockMvc;
    @Autowired private FoodRepository foodRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private FoodPhotoRecognizer recognizer;

    // 보호 API는 온보딩을 마친 회원만 부를 수 있다(REQ-MEMBER-07). 이 테스트의 회원은 DB에 없으므로 온보딩 완료로 둔다
    @BeforeEach
    void onboardedMember() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    // T12
    @Test
    void 인식에_성공하면_201과_Location_후보를_돌려준다() throws Exception {
        Food rice = foodRepository.save(rice());
        given(recognizer.recognize(any(), any()))
                .willReturn(
                        new Recognized(
                                "nyamnyam-vision",
                                "3",
                                "Production",
                                List.of(
                                        new RecognizedFood(
                                                1, "01011001", "쌀밥", new BigDecimal("0.81")),
                                        new RecognizedFood(
                                                2, "02011001", "할머니 손만두", new BigDecimal("0.1")))));

        MvcResult result =
                mockMvc.perform(upload(MEMBER, image(PhotoFixtures.jpeg())))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.success").value(true))
                        .andExpect(jsonPath("$.error").isEmpty())
                        .andExpect(jsonPath("$.data.status").value("RECOGNIZED"))
                        .andExpect(jsonPath("$.data.candidates.length()").value(2))
                        .andExpect(jsonPath("$.data.candidates[0].rank").value(1))
                        .andExpect(jsonPath("$.data.candidates[0].foodId").value(rice.getId()))
                        .andExpect(jsonPath("$.data.candidates[0].foodName").value("쌀밥"))
                        .andExpect(jsonPath("$.data.candidates[0].grams").value(210))
                        .andExpect(jsonPath("$.data.candidates[0].nutrition.kcal").value(273))
                        .andExpect(
                                jsonPath("$.data.candidates[0].nutrition.carbohydrateG")
                                        .value(59.0))
                        .andExpect(jsonPath("$.data.candidates[0].nutrition.proteinG").value(5.3))
                        .andExpect(jsonPath("$.data.candidates[0].nutrition.fatG").value(0.6))
                        .andExpect(
                                jsonPath("$.data.candidates[0].nutritionPer100g.kcal").value(130))
                        .andExpect(jsonPath("$.data.candidates[0].confidence").doesNotExist())
                        .andExpect(jsonPath("$.data.candidates[1].rank").value(2))
                        .andExpect(jsonPath("$.data.candidates[1].foodId").value(nullValue()))
                        .andExpect(jsonPath("$.data.candidates[1].foodName").value("할머니 손만두"))
                        .andExpect(jsonPath("$.data.candidates[1].grams").value(0))
                        .andExpect(jsonPath("$.data.candidates[1].nutrition.kcal").value(0))
                        .andReturn();

        long id = recognitionId(result);
        assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(PATH + "/" + id);
        assertThat(data(result).path("photoUrl").asText()).isEqualTo(PATH + "/" + id + "/photo");
    }

    // T13
    @Test
    void 인식에_실패해도_201이고_후보_없이_사진이_남는다() throws Exception {
        given(recognizer.recognize(any(), any()))
                .willReturn(new Failed(RecognitionFailure.TIMEOUT));

        MvcResult result =
                mockMvc.perform(upload(MEMBER, image(PhotoFixtures.png())))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.data.status").value("FAILED"))
                        .andExpect(jsonPath("$.data.candidates").isArray())
                        .andExpect(jsonPath("$.data.candidates.length()").value(0))
                        .andReturn();

        mockMvc.perform(authorized(get(PATH + "/" + recognitionId(result) + "/photo"), MEMBER))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PhotoFixtures.png()));
    }

    // T14
    @Test
    void 받을_수_없는_업로드는_인식_서버를_부르지_않고_거절한다() throws Exception {
        expectError(
                upload(
                        MEMBER,
                        new MockMultipartFile("file", "a.jpg", "image/jpeg", PhotoFixtures.jpeg())),
                400,
                "INVALID_INPUT");
        expectError(upload(MEMBER, image(new byte[0])), 400, "INVALID_INPUT");
        expectError(upload(MEMBER, image(PhotoFixtures.gif())), 415, "UNSUPPORTED_MEDIA_TYPE");
        expectError(
                upload(MEMBER, image(PhotoFixtures.jpeg(10 * 1024 * 1024 + 1))),
                413,
                "CONTENT_TOO_LARGE");
        expectError(
                authorized(
                        post(PATH).contentType(MediaType.APPLICATION_JSON).content("{\"image\":1}"),
                        MEMBER),
                415,
                "UNSUPPORTED_MEDIA_TYPE");

        then(recognizer).should(never()).recognize(any(), any());
    }

    @Test
    void 클라이언트가_보낸_Content_Type이_아니라_파일로_형식을_정한다() throws Exception {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        MockMultipartFile disguised =
                new MockMultipartFile("image", "meal.jpg", "image/jpeg", PhotoFixtures.webp());

        long id = recognitionId(mockMvc.perform(upload(MEMBER, disguised)).andReturn());

        mockMvc.perform(authorized(get(PATH + "/" + id + "/photo"), MEMBER))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/webp"));
    }

    // T15
    @Test
    void 토큰이_없으면_401_온보딩_전이면_403이다() throws Exception {
        mockMvc.perform(multipart(PATH).file(image(PhotoFixtures.jpeg())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));

        given(onboardingStatus.isOnboarded(anyLong())).willReturn(false);
        mockMvc.perform(upload(MEMBER, image(PhotoFixtures.jpeg())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
    }

    // T16
    @Test
    void 자기_사진_인식만_다시_읽고_다른_회원에게는_없는_것으로_보인다() throws Exception {
        given(recognizer.recognize(any(), any()))
                .willReturn(new Failed(RecognitionFailure.UNAVAILABLE));
        long id =
                recognitionId(
                        mockMvc.perform(upload(MEMBER, image(PhotoFixtures.jpeg()))).andReturn());

        mockMvc.perform(authorized(get(PATH + "/" + id), MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recognitionId").value(id))
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.photoUrl").value(PATH + "/" + id + "/photo"));

        expectError(authorized(get(PATH + "/" + id), MEMBER + 1), 404, "NOT_FOUND");
        expectError(authorized(get(PATH + "/" + id + "/photo"), MEMBER + 1), 404, "NOT_FOUND");
        expectError(authorized(get(PATH + "/" + (id + 1000)), MEMBER), 404, "NOT_FOUND");
        expectError(authorized(get(PATH + "/" + (id + 1000) + "/photo"), MEMBER), 404, "NOT_FOUND");
    }

    // T17
    @Test
    void 사진은_올린_바이트_그대로_형식과_개인_캐시_헤더를_붙여_돌려준다() throws Exception {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        byte[] photo = PhotoFixtures.jpeg(2048);
        long id = recognitionId(mockMvc.perform(upload(MEMBER, image(photo))).andReturn());

        mockMvc.perform(authorized(get(PATH + "/" + id + "/photo"), MEMBER))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/jpeg"))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, 2048))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(photo));
    }

    // S15P31E101-328 T6. S15P31E101-202 플랜 T26을 대신한다. 위치 정보는 저장하기 전에 지운다
    @Test
    void 회원_본인의_사진도_위치_정보를_지운_채_돌려준다() throws Exception {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        byte[] photo = ExifFixtures.jpegWithGps();
        long id = recognitionId(mockMvc.perform(upload(MEMBER, image(photo))).andReturn());

        byte[] body =
                mockMvc.perform(authorized(get(PATH + "/" + id + "/photo"), MEMBER))
                        .andExpect(status().isOk())
                        .andExpect(content().bytes(PhotoGpsRemover.remove(photo, PhotoFormat.JPEG)))
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        assertThat(ExifFixtures.hasGpsValue(body)).isFalse();
        int tiff = ExifFixtures.indexOf(body, new byte[] {'E', 'x', 'i', 'f', 0, 0}) + 6;
        assertThat(ExifFixtures.ifd0(body, tiff))
                .doesNotContainKey(ExifFixtures.GPS_INFO)
                .containsKey(ExifFixtures.ORIENTATION);
    }

    // S15P31E101-328 T7. GPS가 없다고 확인할 수 없는 사진은 받지 않는다
    @Test
    void 구조를_읽을_수_없는_사진은_인식_서버를_부르지_않고_415다() throws Exception {
        expectError(
                upload(MEMBER, image(PhotoFixtures.brokenJpeg())), 415, "UNSUPPORTED_MEDIA_TYPE");

        then(recognizer).should(never()).recognize(any(), any());
        assertThat(
                        entityManager
                                .createQuery(
                                        "select count(r) from MealPhotoRecognition r", Long.class)
                                .getSingleResult())
                .isZero();
    }

    // T18
    @Test
    void API_문서에_사진_인식_계약이_나온다() throws Exception {
        String body =
                mockMvc.perform(get("/v3/api-docs"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        JsonNode root = JSON.readTree(body);

        JsonNode recognize = root.at("/paths/~1api~1v1~1food-recognitions/post");
        assertThat(recognize.path("operationId").asText()).isEqualTo("recognizeMealPhoto");
        assertThat(recognize.path("description").asText())
                .contains("INVALID_INPUT", "CONTENT_TOO_LARGE", "UNSUPPORTED_MEDIA_TYPE")
                .contains("촬영 위치(GPS)는 지우고 보관", "파일 구조를 읽을 수 없는 사진");
        JsonNode form = recognize.at("/requestBody/content/multipart~1form-data/schema");
        assertThat(form.at("/properties/image/format").asText()).isEqualTo("binary");
        assertThat(strings(form.path("required"))).containsExactly("image");
        assertThat(recognize.path("responses").has("201")).isTrue();

        JsonNode get = root.at("/paths/~1api~1v1~1food-recognitions~1{recognitionId}/get");
        assertThat(get.path("operationId").asText()).isEqualTo("getMealPhotoRecognition");

        JsonNode photo = root.at("/paths/~1api~1v1~1food-recognitions~1{recognitionId}~1photo/get");
        assertThat(photo.path("operationId").asText()).isEqualTo("getMealPhoto");
        assertThat(photo.at("/responses/200/content").propertyNames())
                .containsExactlyInAnyOrder("image/jpeg", "image/png", "image/webp");

        JsonNode schemas = root.path("components").path("schemas");
        assertThat(strings(schemas.at("/MealPhotoRecognitionResponse/properties/status/enum")))
                .containsExactly("RECOGNIZED", "FAILED");
        JsonNode candidate = schemas.path("RecognitionCandidateResponse");
        assertThat(candidate.path("properties").has("confidence")).isFalse();
        assertThat(strings(candidate.path("required")))
                .containsExactlyInAnyOrder(
                        "rank", "foodId", "foodName", "grams", "nutrition", "nutritionPer100g");
        // OpenAPI 3.1은 nullable을 type 배열의 "null"로 나타낸다
        assertThat(strings(candidate.at("/properties/foodId/type")))
                .containsExactlyInAnyOrder("integer", "null");
        assertThat(strings(candidate.at("/properties/foodName/type"))).doesNotContain("null");
    }

    private void expectError(RequestBuilder request, int status, String code) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(code));
    }

    private MockMultipartHttpServletRequestBuilder upload(long memberId, MockMultipartFile file) {
        return authorized(multipart(PATH).file(file), memberId);
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B authorized(
            B request, long memberId) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private static MockMultipartFile image(byte[] content) {
        return new MockMultipartFile("image", "meal.jpg", "image/jpeg", content);
    }

    private static JsonNode data(MvcResult result) throws Exception {
        return JSON.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
    }

    private static long recognitionId(MvcResult result) throws Exception {
        return data(result).path("recognitionId").asLong();
    }

    private static List<String> strings(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText).toList();
    }

    private static Food rice() {
        return new Food(
                "S-쌀밥",
                "쌀밥",
                new NutritionPer100g(
                        new BigDecimal("130"),
                        new BigDecimal("28.1"),
                        new BigDecimal("2.5"),
                        new BigDecimal("0.3")),
                210,
                true);
    }
}
