package com.ssafy.kkugi.domain.workout.presentation;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// GET /api/v1/exercises의 응답 형식(API 규약 4장)과 잘못된 쿼리의 400(API 규약 3·5장).
// 공개 경로가 아니므로 로그인한 회원의 액세스 토큰을 붙여 부른다(API 규약 6장, 인증 설계 4장).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ExerciseControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ExerciseRepository exerciseRepository;
    @Autowired private JwtTokenService jwtTokenService;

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

    private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(1L, MemberRole.USER), UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private void save(
            String sourceId, String nameKo, String nameEn, BodyPart bodyPart, Equipment equipment) {
        exerciseRepository.save(new Exercise(sourceId, nameKo, nameEn, bodyPart, equipment, true));
    }
}
