package com.ssafy.kkugi.global.observability;

import io.micrometer.common.KeyValues;
import org.springframework.http.server.observation.DefaultServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/**
 * {@code http.server.requests}의 기본 태그에 {@code synthetic}(true·false)을 더한다. 지표 이름과 다른 태그는 기본 규약
 * 그대로다.
 */
public class SyntheticTrafficObservationConvention
        extends DefaultServerRequestObservationConvention {

    @Override
    public KeyValues getLowCardinalityKeyValues(ServerRequestObservationContext context) {
        return super.getLowCardinalityKeyValues(context)
                .and(
                        SyntheticTraffic.KEY,
                        String.valueOf(SyntheticTraffic.isSynthetic(context.getCarrier())));
    }
}
