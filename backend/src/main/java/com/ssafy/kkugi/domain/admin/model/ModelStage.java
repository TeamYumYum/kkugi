package com.ssafy.kkugi.domain.admin.model;

/**
 * 레지스트리에 등록된 모델 버전의 stage(ADR-0011, {@code ml/registry/README.md}). 추론 서버는 {@link #PRODUCTION} 가운데
 * 가장 높은 버전을 받는다.
 */
public enum ModelStage {
    /** 등록만 했고 교체 후보가 아니다 */
    NONE,
    /** 품질 게이트를 통과한 교체 후보(REQ-ADMIN-12) */
    STAGING,
    /** 사진 인식에 쓰도록 승인한 버전(REQ-ADMIN-13) */
    PRODUCTION,
    /** 예전에 쓰다 보관한 버전. 되돌리기 대상이다 */
    ARCHIVED;

    /** 관리자가 Production으로 올릴 수 있는 stage인지. 교체 후보를 승격하거나 보관한 버전으로 되돌릴 때만 허용한다 */
    public boolean isPromotable() {
        return this == STAGING || this == ARCHIVED;
    }
}
