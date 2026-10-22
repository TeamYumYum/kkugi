package com.ssafy.kkugi.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 정해진 시각에 도는 작업을 켠다. 첫 사용처는 Coaching의 자정 하루 목표 판정이다(S15P31E101-167). */
@Configuration
@EnableScheduling
public class SchedulingConfig {}
