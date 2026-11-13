package com.ssafy.kkugi.domain.admin.model;

/** 레지스트리의 모델 버전 준비 상태(MLflow {@code ModelVersionStatus}). {@link #READY}여야 추론 서버가 내려받을 수 있다. */
public enum ModelVersionStatus {
    PENDING_REGISTRATION,
    FAILED_REGISTRATION,
    READY
}
