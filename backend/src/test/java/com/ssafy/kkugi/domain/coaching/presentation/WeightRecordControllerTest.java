package com.ssafy.kkugi.domain.coaching.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// 플랜 T1~T9. 체중 기록 API의 응답 형식(API 규약 4장), 400 오류(3·5장), 자기 기록만(REQ-NF-02), 로그인 필수(6장).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WeightRecordControllerTest {

    private static final long MEMBER_A = 1L;
    private static final long MEMBER_B = 2L;
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

    @Autowired private MockMvc mockMvc;
    @Autowired private WeightRecordRepository repository;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    // 보호 API는 온보딩을 마친 회원만 부를 수 있다(REQ-MEMBER-07). 이 테스트의 회원은 DB에 없으므로 온보딩 완료로 둔다
    @BeforeEach
    void onboardedMember() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    @Test
    void putCreatesRecord() throws Exception {
        mockMvc.perform(putWeight(MEMBER_A, TODAY, "{\"weightKg\": 65.5}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/weight-records/" + TODAY))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.recordedOn").value(TODAY.toString()))
                .andExpect(jsonPath("$.data.weightKg").value(65.5));
    }

    @Test
    void putSameDayReplacesWeight() throws Exception {
        save(MEMBER_A, TODAY, "65.0");

        mockMvc.perform(putWeight(MEMBER_A, TODAY, "{\"weightKg\": 65.8}"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.data.weightKg").value(65.8));

        assertThat(repository.findByMemberIdAndRecordedOn(MEMBER_A, TODAY))
                .get()
                .extracting(r -> r.getWeight().getValue())
                .isEqualTo(new BigDecimal("65.80"));
        assertThat(repository.count()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"19.99", "300.01"})
    void putRejectsOutOfRange(String weight) throws Exception {
        mockMvc.perform(putWeight(MEMBER_A, TODAY, "{\"weightKg\": " + weight + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("WEIGHT_OUT_OF_RANGE"));

        assertThat(repository.count()).isZero();
    }

    @Test
    void putRejectsFutureDate() throws Exception {
        // 테스트 중 자정을 넘겨도 미래가 되도록 이틀 뒤로
        mockMvc.perform(putWeight(MEMBER_A, TODAY.plusDays(2), "{\"weightKg\": 65.5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("WEIGHT_DATE_IN_FUTURE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1899-12-31", "0001-01-01", "-0001-01-01"})
    void putRejectsTooOldDate(String date) throws Exception {
        mockMvc.perform(
                        authorized(
                                put("/api/v1/weight-records/" + date)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"weightKg\": 65.5}"),
                                MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

        assertThat(repository.count()).isZero();
    }

    @Test
    void putRejectsMissingWeight() throws Exception {
        mockMvc.perform(putWeight(MEMBER_A, TODAY, "{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    void putRejectsBadDate() throws Exception {
        mockMvc.perform(
                        authorized(
                                put("/api/v1/weight-records/2026-13-01")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"weightKg\": 65.5}"),
                                MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    void listReturnsOwnRecordsInRange() throws Exception {
        save(MEMBER_A, LocalDate.of(2026, 10, 5), "66.0");
        save(MEMBER_A, LocalDate.of(2026, 10, 1), "65.0");
        save(MEMBER_A, LocalDate.of(2026, 10, 20), "64.0");
        save(MEMBER_B, LocalDate.of(2026, 10, 5), "80.0");

        mockMvc.perform(
                        authorized(
                                get("/api/v1/weight-records")
                                        .param("from", "2026-10-01")
                                        .param("to", "2026-10-10"),
                                MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].recordedOn").value("2026-10-01"))
                .andExpect(jsonPath("$.data.items[0].weightKg").value(65.0))
                .andExpect(jsonPath("$.data.items[1].recordedOn").value("2026-10-05"))
                .andExpect(jsonPath("$.data.items[1].weightKg").value(66.0));
    }

    @Test
    void listRejectsBadRange() throws Exception {
        String[][] cases = {
            {"2026-10-10", "2026-10-01"},
            {"2025-10-01", "2026-10-02"},
        };
        for (String[] range : cases) {
            mockMvc.perform(
                            authorized(
                                    get("/api/v1/weight-records")
                                            .param("from", range[0])
                                            .param("to", range[1]),
                                    MEMBER_A))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        mockMvc.perform(
                        authorized(
                                get("/api/v1/weight-records").param("to", "2026-10-10"), MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    void listAcceptsExactly366Days() throws Exception {
        mockMvc.perform(
                        authorized(
                                get("/api/v1/weight-records")
                                        .param("from", "2025-10-02")
                                        .param("to", "2026-10-02"),
                                MEMBER_A))
                .andExpect(status().isOk());
    }

    @Test
    void requiresLogin() throws Exception {
        mockMvc.perform(
                        put("/api/v1/weight-records/" + TODAY)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"weightKg\": 65.5}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(
                        get("/api/v1/weight-records")
                                .param("from", "2026-10-01")
                                .param("to", "2026-10-10"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void apiDocsDescribeBothPutResponsesWithBody() throws Exception {
        String put = "$.paths['/api/v1/weight-records/{recordedOn}'].put";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(put + ".responses['200'].content").exists())
                .andExpect(jsonPath(put + ".responses['201'].content").exists())
                .andExpect(jsonPath(put + ".operationId").value("putWeightRecord"))
                .andExpect(
                        jsonPath("$.paths['/api/v1/weight-records'].get.operationId")
                                .value("listWeightRecords"));
    }

    private MockHttpServletRequestBuilder putWeight(long memberId, LocalDate date, String body) {
        return authorized(
                put("/api/v1/weight-records/" + date)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body),
                memberId);
    }

    private MockHttpServletRequestBuilder authorized(
            MockHttpServletRequestBuilder request, long memberId) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private void save(long memberId, LocalDate date, String kg) {
        repository.saveAndFlush(
                WeightRecord.record(memberId, date, WeightKg.of(new BigDecimal(kg)), date));
    }
}
