package com.ssafy.kkugi.domain.admin.application;

import com.ssafy.kkugi.domain.admin.model.ModelStage;
import com.ssafy.kkugi.domain.admin.model.ModelVersionStatus;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.Instant;
import java.util.List;

/**
 * 모델 레지스트리 포트(S15P31E101-655). 구현은 MLflow REST를 부르는 {@code infrastructure/mlflow}다. 다루는 모델은 설정한 이름
 * 하나뿐이다.
 *
 * <p>레지스트리에 닿지 못하거나 해석할 수 없는 응답이면 {@link UnavailableException}을 던진다.
 */
public interface ModelRegistry {

    /** 다루는 등록 모델 이름 */
    String modelName();

    /** 모든 버전. 순서는 정하지 않는다 */
    List<ModelVersion> listVersions();

    /** 버전을 Production으로 올리고 지금 Production인 다른 버전을 모두 Archived로 보관한다 */
    void promoteToProduction(String version);

    /** 버전 태그를 쓴다. 같은 키가 있으면 바꾼다 */
    void setTag(String version, String key, String value);

    /**
     * 모델 버전 하나.
     *
     * @param version 버전 번호(1부터 오르는 정수의 문자열)
     * @param status 레지스트리의 준비 상태. {@code READY}여야 내려받을 수 있다
     * @param runId 만든 run. 없으면 null
     * @param description 설명. 없으면 null
     * @param tags 근거 태그. 키 순서다
     */
    record ModelVersion(
            String version,
            ModelStage stage,
            ModelVersionStatus status,
            Instant createdAt,
            Instant lastUpdatedAt,
            String runId,
            String description,
            List<Tag> tags) {

        public boolean isReady() {
            return status == ModelVersionStatus.READY;
        }

        /** 버전 번호의 정수 값. 레지스트리는 1부터 올린다 */
        public long number() {
            return Long.parseLong(version);
        }
    }

    record Tag(String key, String value) {}

    /** 레지스트리에 닿지 못했다. 원인 문구는 응답에 싣지 않는다 */
    class UnavailableException extends BusinessException {
        public UnavailableException() {
            super(ErrorCode.ADMIN_MODEL_REGISTRY_UNAVAILABLE);
        }
    }
}
