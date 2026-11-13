package com.ssafy.kkugi.domain.admin.application;

import com.ssafy.kkugi.domain.admin.application.ModelRegistry.ModelVersion;
import com.ssafy.kkugi.domain.admin.application.ServingModelProbe.ServingModel;
import com.ssafy.kkugi.domain.admin.model.ModelStage;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 사진 인식 모델 버전 조회와 Production 승격·되돌리기(REQ-ADMIN-13·17, S15P31E101-655). DB에 쓰지 않으므로 트랜잭션이 없다.
 *
 * <p>승격은 {@code ml/registry/README.md} "교체와 되돌리기"와 같은 뜻이다. 대상을 Production으로 올리면서 기존 Production을 모두
 * 보관한다. 보관하지 않으면 두 버전이 함께 Production이 되고, 추론 서버는 더 높은 버전을 받는다. 반영은 추론 서버를 다시 시작해야 한다.
 */
@Slf4j
@Service
public class ModelVersionService {

    static final String APPROVED_BY = "approved_by";
    static final String APPROVED_AT = "approved_at";
    static final String APPROVED_VIA = "approved_via";
    static final String PREVIOUS_PRODUCTION = "previous_production";
    static final String VIA_ADMIN_WEB = "admin-web";
    static final String NO_PRODUCTION = "none";

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Comparator<ModelVersion> NEWEST_FIRST =
            Comparator.comparingLong(ModelVersion::number).reversed();

    private final ModelRegistry registry;
    private final ServingModelProbe servingModelProbe;
    private final Clock clock;

    /**
     * 확인과 전환 사이에 이 서버의 다른 승격이 끼지 않게 묶는다. 서버가 둘이면 짧은 경합이 남지만, 전환마다 기존 Production을 보관하므로 Production은
     * 마지막 전환 하나만 남는다.
     */
    private final ReentrantLock promotionLock = new ReentrantLock();

    @Autowired
    public ModelVersionService(ModelRegistry registry, ServingModelProbe servingModelProbe) {
        this(registry, servingModelProbe, Clock.systemUTC());
    }

    ModelVersionService(ModelRegistry registry, ServingModelProbe servingModelProbe, Clock clock) {
        this.registry = registry;
        this.servingModelProbe = servingModelProbe;
        this.clock = clock;
    }

    /** 모델 이름, 인식 서버가 지금 쓰는 모델, 버전 목록(높은 버전부터). 인식 서버에 닿지 못해도 목록은 돌려준다 */
    public Overview overview() {
        List<ModelVersion> versions =
                registry.listVersions().stream().sorted(NEWEST_FIRST).toList();
        return new Overview(registry.modelName(), servingModelProbe.current(), versions);
    }

    /**
     * 버전을 Production으로 올린다. Staging이면 승격, Archived이면 되돌리기다.
     *
     * @param expectedProduction 관리자가 화면에서 본 Production 버전. 없었으면 null. 지금과 다르면 아무것도 바꾸지 않는다
     * @return 다시 읽은 대상 버전
     */
    public ModelVersion promote(String version, String expectedProduction, long adminId) {
        promotionLock.lock();
        try {
            List<ModelVersion> versions = registry.listVersions();
            ModelVersion target =
                    versions.stream()
                            .filter(v -> v.version().equals(version))
                            .findFirst()
                            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
            if (!target.stage().isPromotable() || !target.isReady()) {
                throw new BusinessException(ErrorCode.ADMIN_MODEL_VERSION_NOT_PROMOTABLE);
            }
            String currentProduction = currentProduction(versions).orElse(null);
            if (!Objects.equals(currentProduction, expectedProduction)) {
                throw new BusinessException(ErrorCode.ADMIN_MODEL_PRODUCTION_CHANGED);
            }
            String approvedAt =
                    OffsetDateTime.now(clock.withZone(SEOUL))
                            .truncatedTo(ChronoUnit.SECONDS)
                            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            String previous = currentProduction == null ? NO_PRODUCTION : currentProduction;
            log.info(
                    "모델 승격 요청: model={} version={} from={} previous={} admin={}",
                    registry.modelName(),
                    version,
                    target.stage(),
                    previous,
                    adminId);
            transition(version, adminId, approvedAt, previous);
            log.info(
                    "모델 승격 완료: model={} version={} previous={} admin={} at={}",
                    registry.modelName(),
                    version,
                    previous,
                    adminId,
                    approvedAt);
            tagApproval(version, adminId, approvedAt, previous);
            return reread(version, target);
        } finally {
            promotionLock.unlock();
        }
    }

    /**
     * Production으로 전환한다. 응답을 받지 못했어도(시간 초과 등) MLflow가 반영했을 수 있으므로 다시 읽어 확인한다. 반영됐으면 성공으로 보고 승인 태그를
     * 이어서 쓴다. 다시 보내면 대상이 이미 Production이라 409가 되어 승인 기록을 남길 길이 없기 때문이다.
     */
    private void transition(String version, long adminId, String approvedAt, String previous) {
        try {
            registry.promoteToProduction(version);
        } catch (ModelRegistry.UnavailableException e) {
            if (!landedInProduction(version)) {
                // 반영됐는지 모를 수도 있다. 반영됐다면 승인자는 이 로그로만 남는다
                log.error(
                        "모델 승격 응답 실패: model={} version={} approved_by=member:{} approved_at={} previous={}",
                        registry.modelName(),
                        version,
                        adminId,
                        approvedAt,
                        previous);
                throw e;
            }
            log.warn(
                    "모델 승격 응답은 실패했지만 반영을 확인했다: model={} version={}", registry.modelName(), version);
        }
    }

    private boolean landedInProduction(String version) {
        try {
            return registry.listVersions().stream()
                    .anyMatch(
                            v -> v.version().equals(version) && v.stage() == ModelStage.PRODUCTION);
        } catch (ModelRegistry.UnavailableException e) {
            return false;
        }
    }

    /** 추론 서버가 받을 Production 버전. 여럿이면 로더처럼 가장 높은 버전이다 */
    private static Optional<String> currentProduction(List<ModelVersion> versions) {
        return versions.stream()
                .filter(v -> v.stage() == ModelStage.PRODUCTION)
                .max(Comparator.comparingLong(ModelVersion::number))
                .map(ModelVersion::version);
    }

    /** 승인 기록. 전환은 이미 끝났으므로 실패해도 되돌리지 않고, 승인자를 로그에 남긴다(REQ-ADMIN-13) */
    private void tagApproval(String version, long adminId, String approvedAt, String previous) {
        try {
            registry.setTag(version, APPROVED_BY, "member:" + adminId);
            registry.setTag(version, APPROVED_AT, approvedAt);
            registry.setTag(version, APPROVED_VIA, VIA_ADMIN_WEB);
            registry.setTag(version, PREVIOUS_PRODUCTION, previous);
        } catch (ModelRegistry.UnavailableException e) {
            log.error(
                    "모델 승격 태그 실패: model={} version={} approved_by=member:{} approved_at={} previous={}",
                    registry.modelName(),
                    version,
                    adminId,
                    approvedAt,
                    previous);
        }
    }

    /** 전환 뒤의 상태. 다시 읽지 못하면 전환은 끝났으므로 stage만 바꿔 돌려준다 */
    private ModelVersion reread(String version, ModelVersion before) {
        try {
            return registry.listVersions().stream()
                    .filter(v -> v.version().equals(version))
                    .findFirst()
                    .orElseThrow(ModelRegistry.UnavailableException::new);
        } catch (ModelRegistry.UnavailableException e) {
            return new ModelVersion(
                    before.version(),
                    ModelStage.PRODUCTION,
                    before.status(),
                    before.createdAt(),
                    before.lastUpdatedAt(),
                    before.runId(),
                    before.description(),
                    before.tags());
        }
    }

    public record Overview(
            String modelName, Optional<ServingModel> serving, List<ModelVersion> versions) {}
}
