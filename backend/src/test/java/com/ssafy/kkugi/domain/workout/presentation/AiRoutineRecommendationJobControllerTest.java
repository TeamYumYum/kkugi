package com.ssafy.kkugi.domain.workout.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.workout.AiRoutineRecommendationFixtures;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 플랜 S15P31E101-807 인수 테스트 T1-T6. 작업 등록과 조회의 HTTP 계약만 본다. 작업 실행은 서비스·워커 테스트가 맡는다. AI 포트만 대역이고 서비스
 * 트랜잭션과 H2는 실제다.
 */
class AiRoutineRecommendationJobControllerTest extends AiRoutineRecommendationFixtures {
    private static final String JOBS = "/api/v1/routine-recommendations/ai/jobs";
    private static final String SURVEY_FIELDS =
            "\"timesPerWeek\":3,\"style\":\"ANY\",\"goal\":\"HEALTH\",\"sessionLength\":\"FROM_45_TO_60\",\"experience\":\"NONE\"";
    @Autowired MockMvc mvc;
    @Autowired JwtTokenService tokens;

    @Test
    void 등록하면_202와_작업ID() throws Exception {
        inlineWorker.pause();
        clearInvocations(recommender);

        JsonNode data = data(register(A, UUID.randomUUID()).andExpect(status().isAccepted()));

        assertThat(data.path("jobId").asLong()).isPositive();
        assertThat(data.path("status").asText()).isEqualTo("PENDING");
        assertThat(data.path("failureCode").isNull()).isTrue();
        assertThat(data.path("result").isNull()).isTrue();
        verify(recommender, never()).recommend(any());
        assertThat(jobRows(A)).isEqualTo(1);
        assertThat(jobRow(data.path("jobId").asLong()).get("status")).isEqualTo("PENDING");
    }

    @Test
    void 같은_clientRequestId는_같은_작업() throws Exception {
        inlineWorker.pause();
        UUID key = UUID.randomUUID();
        long first = data(register(A, key).andExpect(status().isAccepted())).path("jobId").asLong();

        JsonNode again = data(register(A, key).andExpect(status().isAccepted()));

        assertThat(again.path("jobId").asLong()).isEqualTo(first);
        assertThat(again.path("status").asText()).isEqualTo("PENDING");
        assertThat(jobRows(A)).isEqualTo(1);
    }

    @Test
    void 진행_중이면_409() throws Exception {
        inlineWorker.pause();
        register(A, UUID.randomUUID()).andExpect(status().isAccepted());

        error(register(A, UUID.randomUUID()), 409, "WORKOUT_AI_RECOMMENDATION_IN_PROGRESS");

        assertThat(jobRows(A)).isEqualTo(1);
    }

    @Test
    void 저장과_진행_중을_합쳐_5회면_429() throws Exception {
        seedRows(A, thisWeek(), 4);
        inlineWorker.pause();
        register(A, UUID.randomUUID()).andExpect(status().isAccepted());

        error(register(A, UUID.randomUUID()), 429, "WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED");

        assertThat(jobRows(A)).isEqualTo(1);
        assertThat(rows(A)).isEqualTo(4);
    }

    @Test
    void 설문_규칙_위반은_등록하지_않는다() throws Exception {
        inlineWorker.pause();
        clearInvocations(recommender);
        String key = "\"clientRequestId\":\"" + UUID.randomUUID() + "\",";
        List<String> bodies =
                List.of(
                        // 등록 키 없음
                        "{" + SURVEY_FIELDS + "}",
                        // 등록 키가 UUID가 아님
                        "{\"clientRequestId\":\"abc\"," + SURVEY_FIELDS + "}",
                        // 집중·제외 겹침
                        "{"
                                + key
                                + SURVEY_FIELDS
                                + ",\"focusBodyParts\":[\"CHEST\"],\"excludedBodyParts\":[\"CHEST\"]}",
                        // 메모만 있음
                        "{" + key + SURVEY_FIELDS + ",\"goalNote\":\"허리 강화\"}",
                        // 중복 부위
                        "{" + key + SURVEY_FIELDS + ",\"focusBodyParts\":[\"CHEST\",\"CHEST\"]}",
                        // 체중 범위 밖
                        "{" + key + SURVEY_FIELDS + ",\"weightKg\":19.9}",
                        // 주 8회
                        "{"
                                + key
                                + "\"timesPerWeek\":8,\"style\":\"ANY\",\"goal\":\"HEALTH\",\"sessionLength\":\"FROM_45_TO_60\",\"experience\":\"NONE\"}",
                        // 집중할 부위(팔)의 후보가 없음
                        "{" + key + SURVEY_FIELDS + ",\"focusBodyParts\":[\"ARM\"]}");
        for (String body : bodies) {
            error(post(A, body), 400, "INVALID_INPUT");
        }

        verify(recommender, never()).recommend(any());
        assertThat(jobRows(A)).isZero();
    }

    @Test
    void 다른_회원의_작업은_404() throws Exception {
        inlineWorker.pause();
        long jobId =
                data(register(A, UUID.randomUUID()).andExpect(status().isAccepted()))
                        .path("jobId")
                        .asLong();

        String other =
                error(
                        mvc.perform(auth(B, get(JOBS + "/" + jobId))),
                        404,
                        "WORKOUT_AI_RECOMMENDATION_JOB_NOT_FOUND");
        String missing =
                error(
                        mvc.perform(auth(A, get(JOBS + "/" + Long.MAX_VALUE))),
                        404,
                        "WORKOUT_AI_RECOMMENDATION_JOB_NOT_FOUND");

        // 다른 회원의 작업과 없는 작업은 같은 응답이다
        assertThat(errorBody(other)).isEqualTo(errorBody(missing));
        data(mvc.perform(auth(A, get(JOBS + "/" + jobId))).andExpect(status().isOk()));
    }

    @Test
    void 끝난_작업은_조회에서_결과나_실패_코드를_준다() throws Exception {
        long succeeded =
                data(register(A, UUID.randomUUID()).andExpect(status().isAccepted()))
                        .path("jobId")
                        .asLong();
        given(recommender.recommend(any())).willReturn(Optional.empty());
        long failed =
                data(register(B, UUID.randomUUID()).andExpect(status().isAccepted()))
                        .path("jobId")
                        .asLong();

        JsonNode done =
                data(mvc.perform(auth(A, get(JOBS + "/" + succeeded))).andExpect(status().isOk()));
        JsonNode fail =
                data(mvc.perform(auth(B, get(JOBS + "/" + failed))).andExpect(status().isOk()));

        assertThat(done.path("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(done.path("failureCode").isNull()).isTrue();
        JsonNode result = done.path("result");
        assertThat(result.path("recommendationId").asLong()).isPositive();
        assertThat(result.path("comment").asText()).isEqualTo("가슴과 하체를 나눠 했다.");
        assertThat(result.path("remainingCount").asInt()).isEqualTo(4);
        assertThat(result.path("routines").size()).isEqualTo(2);
        assertThat(fail.path("status").asText()).isEqualTo("FAILED");
        assertThat(fail.path("failureCode").asText())
                .isEqualTo("WORKOUT_AI_RECOMMENDATION_UNAVAILABLE");
        assertThat(fail.path("result").isNull()).isTrue();
        assertThat(rows(B)).isZero();
    }

    private ResultActions register(long member, UUID key) throws Exception {
        return post(member, "{\"clientRequestId\":\"" + key + "\"," + SURVEY_FIELDS + "}");
    }

    private ResultActions post(long member, String body) throws Exception {
        return mvc.perform(
                auth(
                        member,
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                        JOBS)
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

    private static String error(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(code))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    /** 요청마다 달라지는 칸(시각, 추적 ID 등)을 빼고 오류 부분만 비교한다. */
    private static JsonNode errorBody(String body) {
        return JsonMapper.builder().build().readTree(body).path("error");
    }

    private static JsonNode data(ResultActions result) throws Exception {
        return JsonMapper.builder()
                .build()
                .readTree(
                        result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
    }
}
