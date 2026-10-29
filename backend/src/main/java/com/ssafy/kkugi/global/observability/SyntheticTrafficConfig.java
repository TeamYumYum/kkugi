package com.ssafy.kkugi.global.observability;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/** 인공 요청 구분(S15P31E101-342). 추적은 OTel Agent 설정이 맡는다(infra compose의 헤더 수집 변수). */
@Configuration
public class SyntheticTrafficConfig {

    /** 이 빈이 있으면 WebMvc 관측 필터가 기본 규약 대신 쓴다. */
    @Bean
    SyntheticTrafficObservationConvention syntheticTrafficObservationConvention() {
        return new SyntheticTrafficObservationConvention();
    }

    /** 관측 필터(HIGHEST_PRECEDENCE + 1) 뒤, 보안 필터(-100) 앞. 인증 실패 로그에도 값이 남는다. */
    @Bean
    FilterRegistrationBean<SyntheticTrafficMdcFilter> syntheticTrafficMdcFilter() {
        FilterRegistrationBean<SyntheticTrafficMdcFilter> registration =
                new FilterRegistrationBean<>(new SyntheticTrafficMdcFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }
}
