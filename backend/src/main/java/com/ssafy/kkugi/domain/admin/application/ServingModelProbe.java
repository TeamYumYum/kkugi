package com.ssafy.kkugi.domain.admin.application;

import java.util.Optional;

/**
 * 사진 인식 서버가 지금 쓰는 모델(REQ-ADMIN-17, S15P31E101-655). 구현은 FastAPI {@code /ai/health}를 부른다. 인식 서버는 기동할
 * 때만 모델을 받으므로, 승격한 뒤 재기동하기 전에는 Production 버전과 다르다.
 */
public interface ServingModelProbe {

    /** 인식 서버에 닿지 못하거나 응답을 해석할 수 없으면 빈 값이다 */
    Optional<ServingModel> current();

    /**
     * @param version 받은 버전. 아직 모델을 찾지 못했으면 null
     * @param stage 받을 때 쓴 stage. 없으면 null
     * @param ready 추론할 수 있는지
     * @param source 모델을 받은 곳. 없으면 null
     */
    record ServingModel(String name, String version, String stage, boolean ready, Source source) {}

    /** 모델을 어디서 받았는지 */
    enum Source {
        /** 레지스트리에서 받았다 */
        REGISTRY,
        /** 레지스트리에 닿지 못해 마지막으로 받은 로컬 캐시로 떴다 */
        CACHE
    }
}
