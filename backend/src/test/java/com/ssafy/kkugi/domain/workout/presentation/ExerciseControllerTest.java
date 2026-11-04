package com.ssafy.kkugi.domain.workout.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordingPolicy;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// GET /api/v1/exercises의 응답 형식(API 규약 4장)과 잘못된 쿼리의 400(API 규약 3·5장).
// 공개 경로가 아니므로 로그인한 회원의 액세스 토큰을 붙여 부른다(API 규약 6장, 인증 설계 4장).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ExerciseControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ExerciseRepository exerciseRepository;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    // 보호 API는 온보딩을 마친 회원만 부를 수 있다(REQ-MEMBER-07). 이 테스트의 회원은 DB에 없으므로 온보딩 완료로 둔다
    @BeforeEach
    void onboardedMember() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    @Test
    void 목록을_규약_형식으로_돌려준다() throws Exception {
        save("0042", "바벨 벤치프레스", "Bench Press: Barbell", BodyPart.CHEST, Equipment.BARBELL);
        save("0050", "덤벨 플라이", "Fly: Dumbbell", BodyPart.CHEST, Equipment.DUMBBELL);
        save("0101", "바벨 스쿼트", "Squat: Barbell", BodyPart.LOWER_BODY, Equipment.BARBELL);

        mockMvc.perform(authorized(get("/api/v1/exercises").param("size", "2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].id").isNumber())
                .andExpect(jsonPath("$.data.items[0].nameKo").value("덤벨 플라이"))
                .andExpect(jsonPath("$.data.items[0].nameEn").value("Fly: Dumbbell"))
                .andExpect(jsonPath("$.data.items[0].bodyPart").value("CHEST"))
                .andExpect(jsonPath("$.data.items[0].equipment").value("DUMBBELL"))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(3));
    }

    @Test
    void size가_없으면_20이다() throws Exception {
        mockMvc.perform(authorized(get("/api/v1/exercises")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.page").value(0));
    }

    @Test
    void 모르는_부위는_400이다() throws Exception {
        mockMvc.perform(authorized(get("/api/v1/exercises").param("bodyPart", "NECK")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    void 유산소_부위_쿼리로_찾는다() throws Exception {
        save("9001", "러닝머신", "Treadmill", BodyPart.CARDIO, Equipment.MACHINE);
        save("0042", "바벨 벤치프레스", "Bench Press: Barbell", BodyPart.CHEST, Equipment.BARBELL);

        mockMvc.perform(authorized(get("/api/v1/exercises").param("bodyPart", "CARDIO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].nameKo").value("러닝머신"))
                .andExpect(jsonPath("$.data.items[0].bodyPart").value("CARDIO"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=0", "size=101", "page=-1", "page=10001"})
    void size나_page가_범위를_벗어나면_400이다(String query) throws Exception {
        String[] pair = query.split("=");
        mockMvc.perform(authorized(get("/api/v1/exercises").param(pair[0], pair[1])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    void 토큰이_없으면_401이다() throws Exception {
        mockMvc.perform(get("/api/v1/exercises"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void 세_기록방식과_중량의미를_응답한다() throws Exception {
        String[][] policies = {
            {"WEIGHT_REPS", "EXTERNAL"},
            {"WEIGHT_REPS", "ADDITIONAL"},
            {"WEIGHT_REPS", "ASSISTANCE"},
            {"REPS", "NONE"},
            {"DURATION", "NONE"}
        };
        for (int i = 0; i < policies.length; i++) {
            exerciseRepository.save(
                    new Exercise(
                            "policy" + i,
                            "정책" + i,
                            "Policy" + i,
                            BodyPart.CORE,
                            Equipment.BODYWEIGHT,
                            true,
                            new ExerciseRecordingPolicy(
                                    ExerciseRecordType.valueOf(policies[i][0]),
                                    ExerciseWeightType.valueOf(policies[i][1]))));
        }
        String response =
                mockMvc.perform(authorized(get("/api/v1/exercises")))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        JsonNode items = JsonMapper.builder().build().readTree(response).path("data").path("items");
        assertThat(items.size()).isEqualTo(5);
        for (int i = 0; i < policies.length; i++) {
            assertThat(items.get(i).path("recordType").asText()).isEqualTo(policies[i][0]);
            assertThat(items.get(i).path("weightType").asText()).isEqualTo(policies[i][1]);
        }
    }

    @Test
    void 그림_URL을_응답하고_그림이_없으면_null이다() throws Exception {
        exerciseRepository.save(
                new Exercise(
                        "0042",
                        "바벨 벤치프레스",
                        "Bench Press: Barbell",
                        BodyPart.CHEST,
                        Equipment.BARBELL,
                        true,
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL),
                        "0042-relaxation.png",
                        "0042-tension.png"));
        save(
                "0003",
                "머신 숄더 프레스",
                "Seated Shoulder Press Machine",
                BodyPart.SHOULDER,
                Equipment.MACHINE);

        mockMvc.perform(authorized(get("/api/v1/exercises")))
                .andExpect(status().isOk())
                // 한국어 이름순이라 머신 숄더 프레스가 먼저다
                .andExpect(jsonPath("$.data.items[0].nameKo").value("머신 숄더 프레스"))
                .andExpect(jsonPath("$.data.items[0].startImageUrl").value(nullValue()))
                .andExpect(jsonPath("$.data.items[0].endImageUrl").value(nullValue()))
                .andExpect(jsonPath("$.data.items[1].nameKo").value("바벨 벤치프레스"))
                .andExpect(
                        jsonPath("$.data.items[1].startImageUrl")
                                .value(
                                        "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/exercise-images/0042-relaxation.png"))
                .andExpect(
                        jsonPath("$.data.items[1].endImageUrl")
                                .value(
                                        "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/exercise-images/0042-tension.png"));
    }

    // 그림은 S3에서 바로 받는다(S15P31E101-280). 서버의 옛 그림 경로는 남아 있지 않다
    @Test
    void 옛_그림_경로는_더_이상_제공하지_않는다() throws Exception {
        mockMvc.perform(authorized(get("/api/v1/exercise-images/0042-relaxation.png")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    @Test
    void 새_필드를_읽지_않는_소비자의_응답은_유지된다() throws Exception {
        save("0042", "바벨 벤치프레스", "Bench Press: Barbell", BodyPart.CHEST, Equipment.BARBELL);
        mockMvc.perform(authorized(get("/api/v1/exercises")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].nameKo").value("바벨 벤치프레스"))
                .andExpect(jsonPath("$.data.items[0].nameEn").value("Bench Press: Barbell"))
                .andExpect(jsonPath("$.data.items[0].bodyPart").value("CHEST"))
                .andExpect(jsonPath("$.data.items[0].equipment").value("BARBELL"))
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void OpenAPI에_두_enum과_응답_필수값이_노출된다() throws Exception {
        String body =
                mockMvc.perform(get("/v3/api-docs"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        JsonNode root = JsonMapper.builder().build().readTree(body);
        JsonNode schema = root.path("components").path("schemas").path("ExerciseResponse");
        assertThat(strings(schema.path("required")))
                .contains(
                        "recordType",
                        "weightType",
                        "id",
                        "nameKo",
                        "nameEn",
                        "bodyPart",
                        "equipment",
                        "startImageUrl",
                        "endImageUrl")
                .doesNotContain("startImagePath", "endImagePath");
        JsonNode record = resolve(root, schema.path("properties").path("recordType"));
        JsonNode weight = resolve(root, schema.path("properties").path("weightType"));
        assertThat(strings(record.path("enum")))
                .containsExactlyInAnyOrder("WEIGHT_REPS", "REPS", "DURATION");
        assertThat(strings(weight.path("enum")))
                .containsExactlyInAnyOrder("EXTERNAL", "ADDITIONAL", "ASSISTANCE", "NONE");
        assertThat(record.path("type").asText()).isEqualTo("string");
        assertThat(weight.path("type").asText()).isEqualTo("string");
        assertThat(record.path("nullable").asBoolean()).isFalse();
        assertThat(weight.path("nullable").asBoolean()).isFalse();
        JsonNode parameters =
                root.path("paths").path("/api/v1/exercises").path("get").path("parameters");
        List<String> names =
                StreamSupport.stream(parameters.spliterator(), false)
                        .map(n -> n.path("name").asText())
                        .toList();
        assertThat(names).containsExactlyInAnyOrder("keyword", "bodyPart", "page", "size");
        // 응답과 쿼리의 부위 enum이 BodyPart 전체(유산소 포함)를 노출한다
        String[] bodyParts =
                java.util.Arrays.stream(BodyPart.values()).map(Enum::name).toArray(String[]::new);
        assertThat(bodyParts).contains("CARDIO");
        assertThat(strings(resolve(root, schema.path("properties").path("bodyPart")).path("enum")))
                .containsExactlyInAnyOrder(bodyParts);
        JsonNode bodyPartQuery =
                StreamSupport.stream(parameters.spliterator(), false)
                        .filter(n -> "bodyPart".equals(n.path("name").asText()))
                        .findFirst()
                        .orElseThrow();
        assertThat(strings(resolve(root, bodyPartQuery.path("schema")).path("enum")))
                .containsExactlyInAnyOrder(bodyParts);
    }

    private static JsonNode resolve(JsonNode root, JsonNode node) {
        return node.has("$ref") ? root.at(node.path("$ref").asText().substring(1)) : node;
    }

    private static List<String> strings(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText).toList();
    }

    private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(1L, MemberRole.USER), UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private void save(
            String sourceId, String nameKo, String nameEn, BodyPart bodyPart, Equipment equipment) {
        exerciseRepository.save(
                new Exercise(
                        sourceId,
                        nameKo,
                        nameEn,
                        bodyPart,
                        equipment,
                        true,
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL)));
    }
}
