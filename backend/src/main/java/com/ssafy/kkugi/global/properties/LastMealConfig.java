package com.ssafy.kkugi.global.properties;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** 배치를 꺼도 조회 서비스에서 마지막 끼니 설정을 사용할 수 있다(S15P31E101-476 A6). */
@Configuration
@EnableConfigurationProperties(LastMealProperties.class)
public class LastMealConfig {}
