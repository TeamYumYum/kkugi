package com.ssafy.kkugi.domain.workout.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.workout.AiRoutineRecommendationFixtures;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Request;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 플랜 S15P31E101-573 인수 테스트 T1-T13과 리뷰 반영 테스트(프로필 없음, 체중, 후보 상한, 공백 메모, 후보 없는 집중 부위). AI 포트만 대역이고
 * 서비스 트랜잭션과 H2는 실제다.
 */
class AiRoutineRecommendationControllerTest extends AiRoutineRecommendationFixtures {
    private static final String BASE = "/api/v1/routine-recommendations/ai";
    private static final String SURVEY =
            """
            {"timesPerWeek":3,"style":"ANY","goal":"HEALTH","sessionLength":"FROM_45_TO_60","experience":"NONE"}
            """;
    @Autowired MockMvc mvc;
    @Autowired JwtTokenService tokens;

    @Test
    void 추천을_받으면_미리보기와_남은_횟수가_온다() throws Exception {
        JsonNode data = data(recommend(A, SURVEY).andExpect(status().isOk()));

        assertThat(data.path("recommendationId").asLong()).isPositive();
        assertThat(data.path("needsMedicalNotice").asBoolean()).isFalse();
        assertThat(data.path("comment").asText()).isEqualTo("가슴과 하체를 나눠 했다.");
        assertThat(data.path("remainingCount").asInt()).isEqualTo(4);
        JsonNode routines = data.path("routines");
        assertThat(routines.size()).isEqualTo(2);
        assertThat(routines.get(0).path("key").asText()).isEqualTo("AI_1");
        assertThat(routines.get(0).path("name").asText()).isEqualTo("상체와 유산소");
        assertThat(routines.get(0).path("timesPerWeek").asInt()).isEqualTo(2);
        assertThat(routines.get(1).path("key").asText()).isEqualTo("AI_2");
        JsonNode first = routines.get(0).path("exercises").get(0);
        assertThat(first.path("slot").asInt()).isEqualTo(1);
        assertThat(first.path("exerciseId").asLong()).isEqualTo(chest);
        assertThat(first.path("nameKo").asText()).isEqualTo("벤치");
        assertThat(first.path("bodyPart").asText()).isEqualTo("CHEST");
        assertThat(first.path("recordType").asText()).isEqualTo("WEIGHT_REPS");
        assertThat(first.propertyNames())
                .containsExactlyInAnyOrder(
                        "slot", "exerciseId", "nameKo", "bodyPart", "recordType");
        assertThat(routines.get(0).path("exercises").get(2).path("slot").asInt()).isEqualTo(3);

        assertThat(rows(A)).isEqualTo(1);
        // 설명은 저장하지 않는다
        String stored =
                jdbc.queryForObject(
                        "select cast(routines as varchar) from ai_routine_recommendation where member_id = ?",
                        String.class,
                        A);
        assertThat(stored).doesNotContain("가슴과 하체를 나눠 했다");
    }

    @Test
    void 주_5회를_넘으면_429() throws Exception {
        seedRows(A, thisWeek(), 5);
        clearInvocations(recommender);

        error(recommend(A, SURVEY), 429, "WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED");

        verify(recommender, never()).recommend(any());
        assertThat(rows(A)).isEqualTo(5);
    }

    @Test
    void 지난주_행은_세지_않는다() throws Exception {
        seedRows(A, thisWeek().minusWeeks(1), 5);

        JsonNode data = data(recommend(A, SURVEY).andExpect(status().isOk()));

        assertThat(data.path("remainingCount").asInt()).isEqualTo(4);
        Integer ordinal =
                jdbc.queryForObject(
                        "select ordinal from ai_routine_recommendation where member_id = ? and week_start_date = ?",
                        Integer.class,
                        A,
                        thisWeek());
        assertThat(ordinal).isEqualTo(1);
    }

    @Test
    void AI가_실패하면_503이고_횟수를_세지_않는다() throws Exception {
        given(recommender.recommend(any())).willReturn(Optional.empty());

        error(recommend(A, SURVEY), 503, "WORKOUT_AI_RECOMMENDATION_UNAVAILABLE");

        assertThat(rows(A)).isZero();
    }

    @Test
    void 설문_규칙_위반은_400() throws Exception {
        // 집중할 부위의 후보가 없는 경우를 시험하려면 제공 중인 팔 운동이 없어야 한다
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from exercise where body_part = 'ARM' and is_active = true",
                                Long.class))
                .isZero();
        clearInvocations(recommender);
        String base =
                "\"timesPerWeek\":3,\"style\":\"ANY\",\"sessionLength\":\"FROM_45_TO_60\",\"experience\":\"NONE\"";
        List<String> bodies =
                List.of(
                        // 집중·제외 겹침
                        "{"
                                + base
                                + ",\"goal\":\"HEALTH\",\"focusBodyParts\":[\"CHEST\"],\"excludedBodyParts\":[\"CHEST\"]}",
                        // CUSTOM인데 메모 없음
                        "{" + base + ",\"goal\":\"CUSTOM\"}",
                        // 메모만 있음
                        "{" + base + ",\"goal\":\"HEALTH\",\"goalNote\":\"허리 강화\"}",
                        // 공백 메모
                        "{" + base + ",\"goal\":\"CUSTOM\",\"goalNote\":\"   \"}",
                        // 불편한 곳 CUSTOM인데 메모 없음
                        "{" + base + ",\"goal\":\"HEALTH\",\"discomfortAreas\":[\"CUSTOM\"]}",
                        // 중복 부위
                        "{"
                                + base
                                + ",\"goal\":\"HEALTH\",\"focusBodyParts\":[\"CHEST\",\"CHEST\"]}",
                        // 주 8회
                        "{\"timesPerWeek\":8,\"style\":\"ANY\",\"goal\":\"HEALTH\",\"sessionLength\":\"FROM_45_TO_60\",\"experience\":\"NONE\"}",
                        // 자유 입력 201자
                        "{"
                                + base
                                + ",\"goal\":\"HEALTH\",\"freeText\":\""
                                + "가".repeat(201)
                                + "\"}",
                        // 체중 범위 밖
                        "{" + base + ",\"goal\":\"HEALTH\",\"weightKg\":19.9}",
                        // 줄 바꿈 없는 공백(U+00A0)과 전각 공백(U+3000)만 있는 메모. AI 서버의 str.strip()은 빈 값으로 본다
                        "{" + base + ",\"goal\":\"CUSTOM\",\"goalNote\":\"\u00a0\u00a0\"}",
                        "{"
                                + base
                                + ",\"goal\":\"HEALTH\",\"discomfortAreas\":[\"CUSTOM\"],\"discomfortNote\":\"\u00a0\u3000\"}",
                        // 집중할 부위(팔)의 후보가 없음
                        "{" + base + ",\"goal\":\"HEALTH\",\"focusBodyParts\":[\"ARM\"]}",
                        // 모든 부위 제외
                        "{"
                                + base
                                + ",\"goal\":\"HEALTH\",\"excludedBodyParts\":[\"LOWER_BODY\",\"BACK\",\"CHEST\",\"SHOULDER\",\"ARM\",\"CORE\",\"CARDIO\"]}");
        for (String body : bodies) {
            error(recommend(A, body), 400, "INVALID_INPUT");
        }

        verify(recommender, never()).recommend(any());
        assertThat(rows(A)).isZero();
    }

    @Test
    void 프로필이_없으면_403() throws Exception {
        given(profiles.findProfile(A)).willReturn(Optional.empty());
        clearInvocations(recommender);

        error(recommend(A, SURVEY), 403, "MEMBER_NOT_ONBOARDED");

        verify(recommender, never()).recommend(any());
        assertThat(rows(A)).isZero();
    }

    @Test
    void 체중이_없으면_시작_체중을_보낸다() throws Exception {
        recommend(A, SURVEY).andExpect(status().isOk());
        String withWeight =
                "{\"timesPerWeek\":3,\"style\":\"ANY\",\"goal\":\"HEALTH\",\"sessionLength\":\"FROM_45_TO_60\",\"experience\":\"NONE\",\"weightKg\":72.5}";
        recommend(A, withWeight).andExpect(status().isOk());

        ArgumentCaptor<Request> sent = ArgumentCaptor.forClass(Request.class);
        verify(recommender, times(2)).recommend(sent.capture());
        assertThat(sent.getAllValues())
                .extracting(r -> r.profile().weightKg())
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("60.0"), new BigDecimal("72.5"));
        assertThat(sent.getAllValues().getFirst().profile().gender()).isEqualTo("FEMALE");
        assertThat(sent.getAllValues().getFirst().profile().activityLevel()).isEqualTo("MODERATE");
    }

    @Test
    void 후보가_400개를_넘으면_AI를_부르지_않고_503() throws Exception {
        for (int i = 0; i < 400; i++) {
            exercise("추가" + i, BodyPart.BACK, ExerciseRecordType.WEIGHT_REPS);
        }
        clearInvocations(recommender);

        error(recommend(A, SURVEY), 503, "WORKOUT_AI_RECOMMENDATION_UNAVAILABLE");

        verify(recommender, never()).recommend(any());
        assertThat(rows(A)).isZero();
    }

    @Test
    void 사용_현황() throws Exception {
        seedRows(A, thisWeek(), 2);
        seedRows(A, thisWeek().minusWeeks(1), 1);

        JsonNode data = data(mvc.perform(auth(A, get(BASE))).andExpect(status().isOk()));

        assertThat(data.path("usedCount").asInt()).isEqualTo(2);
        assertThat(data.path("remainingCount").asInt()).isEqualTo(3);
        OffsetDateTime resetsAt = OffsetDateTime.parse(data.path("resetsAt").asText());
        assertThat(resetsAt.toInstant())
                .isEqualTo(
                        thisWeek().plusWeeks(1).atStartOfDay(WorkoutRecordData.SEOUL).toInstant());
        assertThat(resetsAt.getOffset().getTotalSeconds()).isEqualTo(9 * 3600);
        JsonNode items = data.path("recommendations");
        assertThat(items.size()).isEqualTo(2);
        assertThat(items.get(0).path("recommendationId").asLong()).isPositive();
        assertThat(items.get(0).path("createdAt").asText()).endsWith("+09:00");
    }

    @Test
    void 추천을_다시_본다() throws Exception {
        String body =
                "{\"timesPerWeek\":3,\"style\":\"ANY\",\"goal\":\"HEALTH\",\"sessionLength\":\"FROM_45_TO_60\",\"experience\":\"NONE\",\"discomfortAreas\":[\"KNEE\"]}";
        JsonNode created = data(recommend(A, body).andExpect(status().isOk()));
        long id = created.path("recommendationId").asLong();

        JsonNode again =
                data(mvc.perform(auth(A, get(BASE + "/" + id))).andExpect(status().isOk()));

        assertThat(again.path("recommendationId").asLong()).isEqualTo(id);
        assertThat(again.path("routines")).isEqualTo(created.path("routines"));
        assertThat(created.path("needsMedicalNotice").asBoolean()).isTrue();
        assertThat(again.path("needsMedicalNotice").asBoolean()).isTrue();
        assertThat(again.path("comment").isNull()).isTrue();
        assertThat(again.path("remainingCount").asInt()).isEqualTo(4);
    }

    @Test
    void 저장하면_루틴이_생긴다() throws Exception {
        long id = recommendedId();
        String body =
                """
                {"routines":[{"key":"AI_1","exercises":[
                  {"slot":1,"exerciseId":%d},{"slot":2,"exerciseId":%d},{"slot":3,"exerciseId":%d}]}]}
                """
                        .formatted(chest, core, cardio);

        JsonNode items = data(save(A, id, body).andExpect(status().isOk())).path("items");

        assertThat(items.size()).isEqualTo(1);
        assertThat(items.get(0).path("name").asText()).isEqualTo("상체와 유산소");
        JsonNode bench = items.get(0).path("exercises").get(0);
        assertThat(bench.path("restSeconds").asInt()).isEqualTo(90);
        assertThat(bench.path("targets").size()).isEqualTo(3);
        assertThat(bench.path("targets").get(0).path("targetReps").asInt()).isEqualTo(10);
        assertThat(bench.path("targets").get(0).path("targetWeightKg").decimalValue().signum())
                .isZero();
        JsonNode crunch = items.get(0).path("exercises").get(1);
        assertThat(crunch.path("restSeconds").asInt()).isEqualTo(60);
        assertThat(crunch.path("targets").size()).isEqualTo(2);
        assertThat(crunch.path("targets").get(0).path("targetReps").asInt()).isEqualTo(15);
        JsonNode run = items.get(0).path("exercises").get(2);
        assertThat(run.path("restSeconds").asInt()).isZero();
        assertThat(run.path("targets").size()).isEqualTo(1);
        assertThat(run.path("targets").get(0).path("targetDurationSeconds").asInt()).isEqualTo(600);
        assertThat(routineCount(A)).isEqualTo(1);
    }

    @Test
    void 종류가_다른_운동으로_바꾸면_기본_목표() throws Exception {
        long id = recommendedId();
        // 유지 목표, 무게·횟수 자리(1번)를 횟수 종목으로 바꾼다. 보조 자리의 기본 목표는 2세트 12회다(D52)
        String body =
                "{\"routines\":[{\"key\":\"AI_1\",\"exercises\":[{\"slot\":1,\"exerciseId\":%d}]}]}"
                        .formatted(core);

        JsonNode exercise =
                data(save(A, id, body).andExpect(status().isOk()))
                        .path("items")
                        .get(0)
                        .path("exercises")
                        .get(0);

        assertThat(exercise.path("exerciseId").asLong()).isEqualTo(core);
        assertThat(exercise.path("restSeconds").asInt()).isEqualTo(90);
        assertThat(exercise.path("targets").size()).isEqualTo(2);
        assertThat(exercise.path("targets").get(0).path("targetReps").asInt()).isEqualTo(12);
    }

    @Test
    void 유산소_자리에_근력_운동은_400() throws Exception {
        long id = recommendedId();
        String body =
                "{\"routines\":[{\"key\":\"AI_1\",\"exercises\":[{\"slot\":3,\"exerciseId\":%d}]}]}"
                        .formatted(legs);

        error(save(A, id, body), 400, "WORKOUT_ROUTINE_INVALID");

        assertThat(routineCount(A)).isZero();
    }

    @Test
    void 다른_회원의_추천은_404() throws Exception {
        long id = recommendedId();
        String body =
                "{\"routines\":[{\"key\":\"AI_1\",\"exercises\":[{\"slot\":1,\"exerciseId\":%d}]}]}"
                        .formatted(chest);

        error(
                mvc.perform(auth(B, get(BASE + "/" + id))),
                404,
                "WORKOUT_AI_RECOMMENDATION_NOT_FOUND");
        error(save(B, id, body), 404, "WORKOUT_AI_RECOMMENDATION_NOT_FOUND");

        assertThat(routineCount(B)).isZero();
        assertThat(routineCount(A)).isZero();
    }

    @Test
    void 잘못된_키나_자리는_400() throws Exception {
        long id = recommendedId();
        List<String> bodies =
                List.of(
                        "{\"routines\":[{\"key\":\"AI_9\",\"exercises\":[{\"slot\":1,\"exerciseId\":%d}]}]}"
                                .formatted(chest),
                        "{\"routines\":[{\"key\":\"AI_1\",\"exercises\":[{\"slot\":4,\"exerciseId\":%d}]}]}"
                                .formatted(chest),
                        "{\"routines\":[{\"key\":\"AI_1\",\"exercises\":[{\"slot\":1,\"exerciseId\":%d},{\"slot\":1,\"exerciseId\":%d}]}]}"
                                .formatted(chest, chest));
        for (String body : bodies) {
            error(save(A, id, body), 400, "WORKOUT_ROUTINE_INVALID");
        }
        assertThat(routineCount(A)).isZero();
    }

    @Test
    void 꺼진_운동은_저장할_수_없다() throws Exception {
        long id = recommendedId();
        deactivate(chest);
        String body =
                "{\"routines\":[{\"key\":\"AI_1\",\"exercises\":[{\"slot\":1,\"exerciseId\":%d},{\"slot\":2,\"exerciseId\":%d}]}]}"
                        .formatted(chest, core);

        error(save(A, id, body), 400, "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE");

        assertThat(routineCount(A)).isZero();
    }

    private long recommendedId() throws Exception {
        return data(recommend(A, SURVEY).andExpect(status().isOk()))
                .path("recommendationId")
                .asLong();
    }

    private ResultActions recommend(long member, String body) throws Exception {
        return mvc.perform(
                auth(member, post(BASE).contentType(MediaType.APPLICATION_JSON).content(body)));
    }

    private ResultActions save(long member, long id, String body) throws Exception {
        return mvc.perform(
                auth(
                        member,
                        post(BASE + "/" + id + "/routines")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body)));
    }

    private MockHttpServletRequestBuilder auth(long member, MockHttpServletRequestBuilder request) {
        return request.header(
                HttpHeaders.AUTHORIZATION,
                "Bearer "
                        + tokens.createAccessToken(
                                new AuthenticatedMember(member, MemberRole.USER),
                                UUID.randomUUID().toString()));
    }

    private static void error(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(code));
    }

    private static JsonNode data(ResultActions result) throws Exception {
        return JsonMapper.builder()
                .build()
                .readTree(
                        result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
    }
}
