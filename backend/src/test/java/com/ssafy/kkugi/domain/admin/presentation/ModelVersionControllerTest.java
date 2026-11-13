package com.ssafy.kkugi.domain.admin.presentation;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.admin.application.ModelRegistry;
import com.ssafy.kkugi.domain.admin.application.ModelRegistry.ModelVersion;
import com.ssafy.kkugi.domain.admin.application.ModelRegistry.Tag;
import com.ssafy.kkugi.domain.admin.application.ServingModelProbe;
import com.ssafy.kkugi.domain.admin.application.ServingModelProbe.ServingModel;
import com.ssafy.kkugi.domain.admin.model.ModelStage;
import com.ssafy.kkugi.domain.admin.model.ModelVersionStatus;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 플랜 S15P31E101-655 T13~T18. 모델 버전 조회·승격 API의 응답(API 규약 4장), 오류(5장), 인가(6장).
@SpringBootTest
@AutoConfigureMockMvc
class ModelVersionControllerTest {

    private static final String PATH = "/api/v1/admin/model-versions";
    private static final long ADMIN = 9L;
    private static final long USER = 2L;
    private static final String EXPECT_V1 = "{\"expectedProductionVersion\":\"1\"}";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private ModelRegistry registry;
    @MockitoBean private ServingModelProbe servingModelProbe;

    private final List<ModelVersion> versions = new ArrayList<>();

    @BeforeEach
    void setUp() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        given(registry.modelName()).willReturn("nyamnyam-vision");
        versions.add(version("1", ModelStage.PRODUCTION, List.of(new Tag("gate_passed", "true"))));
        versions.add(version("2", ModelStage.STAGING, List.of()));
        given(registry.listVersions()).willAnswer(invocation -> List.copyOf(versions));
        given(servingModelProbe.current())
                .willReturn(
                        Optional.of(
                                new ServingModel(
                                        "nyamnyam-vision",
                                        "1",
                                        "Production",
                                        true,
                                        ServingModelProbe.Source.REGISTRY)));
    }

    // T13
    @Test
    void admin_lists_versions() throws Exception {
        mockMvc.perform(as(get(PATH), ADMIN, MemberRole.ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.modelName").value("nyamnyam-vision"))
                .andExpect(jsonPath("$.data.serving.version").value("1"))
                .andExpect(jsonPath("$.data.serving.ready").value(true))
                .andExpect(jsonPath("$.data.serving.source").value("REGISTRY"))
                .andExpect(jsonPath("$.data.versions[0].version").value("2"))
                .andExpect(jsonPath("$.data.versions[0].stage").value("STAGING"))
                .andExpect(jsonPath("$.data.versions[0].description").value(nullValue()))
                .andExpect(jsonPath("$.data.versions[1].stage").value("PRODUCTION"))
                .andExpect(jsonPath("$.data.versions[1].status").value("READY"))
                .andExpect(
                        jsonPath("$.data.versions[1].createdAt").value("2026-11-10T21:00:00+09:00"))
                .andExpect(jsonPath("$.data.versions[1].runId").value("run-1"))
                .andExpect(jsonPath("$.data.versions[1].tags[0].key").value("gate_passed"))
                .andExpect(jsonPath("$.data.versions[1].tags[0].value").value("true"));
    }

    // T14
    @Test
    void user_is_forbidden() throws Exception {
        mockMvc.perform(as(get(PATH), USER, MemberRole.USER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        mockMvc.perform(
                        as(post(PATH + "/2/promote"), USER, MemberRole.USER)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(EXPECT_V1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        verifyNoInteractions(registry, servingModelProbe);
    }

    @Test
    void anonymous_is_unauthorized() throws Exception {
        mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        verifyNoInteractions(registry);
    }

    // T15
    @Test
    void registry_down_is_503() throws Exception {
        given(registry.listVersions()).willThrow(new ModelRegistry.UnavailableException());

        mockMvc.perform(as(get(PATH), ADMIN, MemberRole.ADMIN))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("ADMIN_MODEL_REGISTRY_UNAVAILABLE"))
                .andExpect(jsonPath("$.error.message").value("모델 정보를 불러올 수 없다"));
    }

    // T16
    @Test
    void admin_promotes() throws Exception {
        willAnswer(
                        invocation -> {
                            versions.replaceAll(
                                    v ->
                                            v.version().equals("2")
                                                    ? version("2", ModelStage.PRODUCTION, List.of())
                                                    : version(
                                                            v.version(),
                                                            ModelStage.ARCHIVED,
                                                            v.tags()));
                            return null;
                        })
                .given(registry)
                .promoteToProduction("2");

        mockMvc.perform(
                        as(post(PATH + "/2/promote"), ADMIN, MemberRole.ADMIN)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(EXPECT_V1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value("2"))
                .andExpect(jsonPath("$.data.stage").value("PRODUCTION"));

        verify(registry).promoteToProduction("2");
        verify(registry).setTag("2", "approved_by", "member:9");
        verify(registry).setTag("2", "previous_production", "1");
    }

    @Test
    void stale_expected_production_is_409() throws Exception {
        mockMvc.perform(
                        as(post(PATH + "/2/promote"), ADMIN, MemberRole.ADMIN)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"expectedProductionVersion\":null}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ADMIN_MODEL_PRODUCTION_CHANGED"));
        verify(registry, never()).promoteToProduction(any());
    }

    @Test
    void promoting_production_is_409() throws Exception {
        mockMvc.perform(
                        as(post(PATH + "/1/promote"), ADMIN, MemberRole.ADMIN)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(EXPECT_V1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ADMIN_MODEL_VERSION_NOT_PROMOTABLE"));
    }

    @Test
    void missing_version_is_404() throws Exception {
        mockMvc.perform(
                        as(post(PATH + "/7/promote"), ADMIN, MemberRole.ADMIN)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(EXPECT_V1))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    // T17
    @Test
    void invalid_version_is_400() throws Exception {
        for (String path : List.of(PATH + "/0/promote", PATH + "/abc/promote")) {
            mockMvc.perform(
                            as(post(path), ADMIN, MemberRole.ADMIN)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(EXPECT_V1))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        mockMvc.perform(
                        as(post(PATH + "/2/promote"), ADMIN, MemberRole.ADMIN)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"expectedProductionVersion\":\"v1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.message", not(containsString("Pattern"))));
        verify(registry, never()).promoteToProduction(any());
    }

    // T18
    @Test
    void serving_unknown_still_lists() throws Exception {
        given(servingModelProbe.current()).willReturn(Optional.empty());

        mockMvc.perform(as(get(PATH), ADMIN, MemberRole.ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.serving").value(nullValue()))
                .andExpect(jsonPath("$.data.versions.length()").value(2));
    }

    private static ModelVersion version(String version, ModelStage stage, List<Tag> tags) {
        // 2026-11-10 21:00 KST
        Instant created = Instant.parse("2026-11-10T12:00:00Z");
        return new ModelVersion(
                version,
                stage,
                ModelVersionStatus.READY,
                created,
                created,
                "run-" + version,
                null,
                tags);
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder request, long memberId, MemberRole role) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, role), UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
