package com.ssafy.kkugi.domain.admin.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.admin.application.ModelRegistry.ModelVersion;
import com.ssafy.kkugi.domain.admin.application.ModelRegistry.Tag;
import com.ssafy.kkugi.domain.admin.application.ServingModelProbe.ServingModel;
import com.ssafy.kkugi.domain.admin.model.ModelStage;
import com.ssafy.kkugi.domain.admin.model.ModelVersionStatus;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

// 플랜 S15P31E101-655 T5~T11. 승격·되돌리기 규칙과 승인 기록. 레지스트리는 MLflow처럼 동작하는 메모리 구현이다.
class ModelVersionServiceTest {

    private static final long ADMIN = 9L;
    // 2026-11-12 10:15:30 KST
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-11-12T01:15:30.456Z"), ZoneOffset.UTC);

    private final FakeRegistry registry = new FakeRegistry();
    private final ModelVersionService service =
            new ModelVersionService(
                    registry,
                    () ->
                            Optional.of(
                                    new ServingModel(
                                            "nyamnyam-vision",
                                            "1",
                                            "Production",
                                            true,
                                            ServingModelProbe.Source.REGISTRY)),
                    CLOCK);

    // T5
    @Test
    void promotes_staging_and_tags_approver() {
        registry.add("1", ModelStage.PRODUCTION);
        registry.add("2", ModelStage.STAGING);

        ModelVersion promoted = service.promote("2", "1", ADMIN);

        assertThat(registry.stageOf("2")).isEqualTo(ModelStage.PRODUCTION);
        assertThat(registry.stageOf("1")).isEqualTo(ModelStage.ARCHIVED);
        assertThat(registry.tagsOf("2"))
                .containsEntry("approved_by", "member:9")
                .containsEntry("approved_at", "2026-11-12T10:15:30+09:00")
                .containsEntry("approved_via", "admin-web")
                .containsEntry("previous_production", "1");
        assertThat(promoted.stage()).isEqualTo(ModelStage.PRODUCTION);
        assertThat(promoted.tags()).contains(new Tag("approved_by", "member:9"));
    }

    @Test
    void first_promotion_without_production() {
        registry.add("1", ModelStage.STAGING);

        service.promote("1", null, ADMIN);

        assertThat(registry.stageOf("1")).isEqualTo(ModelStage.PRODUCTION);
        assertThat(registry.tagsOf("1")).containsEntry("previous_production", "none");
    }

    // T6
    @Test
    void rolls_back_archived_version() {
        registry.add("1", ModelStage.ARCHIVED);
        registry.add("2", ModelStage.PRODUCTION);

        service.promote("1", "2", ADMIN);

        assertThat(registry.stageOf("1")).isEqualTo(ModelStage.PRODUCTION);
        assertThat(registry.stageOf("2")).isEqualTo(ModelStage.ARCHIVED);
        assertThat(registry.tagsOf("1")).containsEntry("previous_production", "2");
    }

    // T7
    @Test
    void rejects_production_none_and_not_ready() {
        registry.add("1", ModelStage.PRODUCTION);
        registry.add("2", ModelStage.NONE);
        registry.add("3", ModelStage.STAGING, ModelVersionStatus.PENDING_REGISTRATION);

        for (String version : List.of("1", "2", "3")) {
            assertThatThrownBy(() -> service.promote(version, "1", ADMIN))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.ADMIN_MODEL_VERSION_NOT_PROMOTABLE);
        }
        assertThat(registry.transitions).isEmpty();
    }

    // T8
    @Test
    void rejects_when_production_changed() {
        registry.add("1", ModelStage.ARCHIVED);
        registry.add("2", ModelStage.PRODUCTION);
        registry.add("3", ModelStage.STAGING);

        assertThatThrownBy(() -> service.promote("3", "1", ADMIN))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_MODEL_PRODUCTION_CHANGED);
        // 화면은 Production이 없다고 봤는데 지금은 있다
        assertThatThrownBy(() -> service.promote("3", null, ADMIN))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_MODEL_PRODUCTION_CHANGED);
        assertThat(registry.transitions).isEmpty();
        assertThat(registry.tagsOf("3")).isEmpty();
    }

    // T9
    @Test
    void missing_version_is_not_found() {
        registry.add("1", ModelStage.PRODUCTION);

        assertThatThrownBy(() -> service.promote("9", "1", ADMIN))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(registry.transitions).isEmpty();
    }

    // T10
    @Test
    void tag_failure_keeps_promotion() {
        registry.add("1", ModelStage.PRODUCTION);
        registry.add("2", ModelStage.STAGING);
        registry.failTags = true;

        ModelVersion promoted = service.promote("2", "1", ADMIN);

        assertThat(promoted.stage()).isEqualTo(ModelStage.PRODUCTION);
        assertThat(registry.stageOf("2")).isEqualTo(ModelStage.PRODUCTION);
    }

    // T11
    @Test
    void highest_production_is_current() {
        // 보관 옵션 없이 올린 예전 상태: 두 버전이 함께 Production이고 로더는 높은 v2를 받는다
        registry.add("1", ModelStage.PRODUCTION);
        registry.add("2", ModelStage.PRODUCTION);
        registry.add("3", ModelStage.STAGING);

        assertThatThrownBy(() -> service.promote("3", "1", ADMIN))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_MODEL_PRODUCTION_CHANGED);

        service.promote("3", "2", ADMIN);

        assertThat(registry.stageOf("1")).isEqualTo(ModelStage.ARCHIVED);
        assertThat(registry.stageOf("2")).isEqualTo(ModelStage.ARCHIVED);
        assertThat(registry.stageOf("3")).isEqualTo(ModelStage.PRODUCTION);
    }

    // 리뷰 R1 F1: MLflow는 전환을 반영했는데 응답만 늦었다
    @Test
    void late_transition_response_still_tags_when_landed() {
        registry.add("1", ModelStage.PRODUCTION);
        registry.add("2", ModelStage.STAGING);
        registry.loseTransitionResponse = true;

        ModelVersion promoted = service.promote("2", "1", ADMIN);

        assertThat(promoted.stage()).isEqualTo(ModelStage.PRODUCTION);
        assertThat(registry.tagsOf("2")).containsEntry("approved_by", "member:9");
    }

    @Test
    void failed_transition_is_unavailable_without_tags() {
        registry.add("1", ModelStage.PRODUCTION);
        registry.add("2", ModelStage.STAGING);
        registry.failTransition = true;

        assertThatThrownBy(() -> service.promote("2", "1", ADMIN))
                .isInstanceOf(ModelRegistry.UnavailableException.class);
        assertThat(registry.stageOf("2")).isEqualTo(ModelStage.STAGING);
        assertThat(registry.tagsOf("2")).isEmpty();
    }

    // 리뷰 R1 F3: 전환 뒤 다시 읽지 못하면 전환 전 값에 stage만 Production으로 돌려준다
    @Test
    void reread_failure_returns_promoted_stage() {
        registry.add("1", ModelStage.PRODUCTION);
        registry.add("2", ModelStage.STAGING);
        registry.failReadsAfterTransition = true;

        ModelVersion promoted = service.promote("2", "1", ADMIN);

        assertThat(promoted.version()).isEqualTo("2");
        assertThat(promoted.stage()).isEqualTo(ModelStage.PRODUCTION);
        assertThat(promoted.runId()).isEqualTo("run-2");
        assertThat(registry.stageOf("2")).isEqualTo(ModelStage.PRODUCTION);
    }

    @Test
    void overview_sorts_versions_numerically_newest_first() {
        registry.add("2", ModelStage.ARCHIVED);
        registry.add("10", ModelStage.STAGING);
        registry.add("9", ModelStage.PRODUCTION);

        ModelVersionService.Overview overview = service.overview();

        assertThat(overview.modelName()).isEqualTo("nyamnyam-vision");
        assertThat(overview.versions())
                .extracting(ModelVersion::version)
                .containsExactly("10", "9", "2");
        assertThat(overview.serving()).map(ServingModel::version).contains("1");
    }

    /** MLflow처럼 동작하는 메모리 레지스트리. 승격은 기존 Production을 보관한다 */
    private static final class FakeRegistry implements ModelRegistry {

        private final Map<String, ModelStage> stages = new LinkedHashMap<>();
        private final Map<String, ModelVersionStatus> statuses = new LinkedHashMap<>();
        private final Map<String, Map<String, String>> tags = new LinkedHashMap<>();
        private final List<String> transitions = new ArrayList<>();
        private boolean failTags;

        /** 전환은 반영하고 응답만 잃는다(시간 초과) */
        private boolean loseTransitionResponse;

        /** 전환 뒤 읽기가 실패한다 */
        private boolean failReadsAfterTransition;

        /** 전환 자체가 실패한다 */
        private boolean failTransition;

        void add(String version, ModelStage stage) {
            add(version, stage, ModelVersionStatus.READY);
        }

        void add(String version, ModelStage stage, ModelVersionStatus status) {
            stages.put(version, stage);
            statuses.put(version, status);
            tags.put(version, new LinkedHashMap<>());
        }

        ModelStage stageOf(String version) {
            return stages.get(version);
        }

        Map<String, String> tagsOf(String version) {
            return tags.get(version);
        }

        @Override
        public String modelName() {
            return "nyamnyam-vision";
        }

        @Override
        public List<ModelVersion> listVersions() {
            if (failReadsAfterTransition && !transitions.isEmpty()) {
                throw new UnavailableException();
            }
            return stages.keySet().stream()
                    .map(
                            v ->
                                    new ModelVersion(
                                            v,
                                            stages.get(v),
                                            statuses.get(v),
                                            Instant.EPOCH,
                                            Instant.EPOCH,
                                            "run-" + v,
                                            null,
                                            tags.get(v).entrySet().stream()
                                                    .map(e -> new Tag(e.getKey(), e.getValue()))
                                                    .toList()))
                    .toList();
        }

        @Override
        public void promoteToProduction(String version) {
            if (failTransition) {
                throw new UnavailableException();
            }
            transitions.add(version);
            stages.replaceAll((v, s) -> s == ModelStage.PRODUCTION ? ModelStage.ARCHIVED : s);
            stages.put(version, ModelStage.PRODUCTION);
            if (loseTransitionResponse) {
                throw new UnavailableException();
            }
        }

        @Override
        public void setTag(String version, String key, String value) {
            if (failTags) {
                throw new UnavailableException();
            }
            tags.get(version).put(key, value);
        }
    }
}
