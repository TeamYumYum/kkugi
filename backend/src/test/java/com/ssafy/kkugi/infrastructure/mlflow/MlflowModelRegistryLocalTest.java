package com.ssafy.kkugi.infrastructure.mlflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.admin.application.ModelRegistry.ModelVersion;
import com.ssafy.kkugi.domain.admin.application.ModelVersionService;
import com.ssafy.kkugi.domain.admin.model.ModelStage;
import com.ssafy.kkugi.global.properties.MlflowProperties;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * 플랜 S15P31E101-655 대체 검증. 로컬 MLflow(compose와 같은 {@code ghcr.io/mlflow/mlflow:v3.16.1})에 대고 승격과
 * 되돌리기를 실제로 해 본다. 운영 MLflow에 대고 돌리지 않는다. 환경 변수가 없으면 건너뛴다.
 *
 * <p>준비: 빈 MLflow에 {@code nyamnyam-vision} v1(Production), v2(Staging)를 만들고 {@code
 * MLFLOW_LOCAL_TEST_URI=http://127.0.0.1:<포트>}로 실행한다.
 */
@EnabledIfEnvironmentVariable(
        named = "MLFLOW_LOCAL_TEST_URI",
        matches = "http://(127\\.0\\.0\\.1|localhost):\\d+")
class MlflowModelRegistryLocalTest {

    @Test
    void promote_and_roll_back_against_local_mlflow() {
        MlflowModelRegistry registry =
                new MlflowModelRegistry(
                        new MlflowProperties(
                                System.getenv("MLFLOW_LOCAL_TEST_URI"),
                                "nyamnyam-vision",
                                Duration.ofSeconds(2),
                                Duration.ofSeconds(5)));
        ModelVersionService service = new ModelVersionService(registry, Optional::empty);

        service.promote("2", "1", 9L);

        assertThat(stages(registry))
                .containsEntry("1", ModelStage.ARCHIVED)
                .containsEntry("2", ModelStage.PRODUCTION);
        ModelVersion v2 = find(registry, "2");
        assertThat(v2.tags())
                .extracting(t -> t.key() + "=" + t.value())
                .contains(
                        "approved_by=member:9",
                        "approved_via=admin-web",
                        "previous_production=1",
                        "gate_passed=true");
        assertThat(v2.tags()).anyMatch(t -> t.key().equals("approved_at"));

        service.promote("1", "2", 9L);

        Map<String, ModelStage> after = stages(registry);
        assertThat(after)
                .containsEntry("1", ModelStage.PRODUCTION)
                .containsEntry("2", ModelStage.ARCHIVED);
        assertThat(after.values().stream().filter(s -> s == ModelStage.PRODUCTION)).hasSize(1);
        assertThat(find(registry, "1").tags())
                .extracting(t -> t.key() + "=" + t.value())
                .contains("previous_production=2");
    }

    private static Map<String, ModelStage> stages(MlflowModelRegistry registry) {
        return registry.listVersions().stream()
                .collect(Collectors.toMap(ModelVersion::version, ModelVersion::stage));
    }

    private static ModelVersion find(MlflowModelRegistry registry, String version) {
        List<ModelVersion> versions = registry.listVersions();
        return versions.stream().filter(v -> v.version().equals(version)).findFirst().orElseThrow();
    }
}
