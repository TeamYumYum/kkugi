package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.global.properties.AiProperties;
import com.ssafy.kkugi.global.properties.FakeVisionProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** FastAPI 호출 설정을 등록한다. 클라이언트는 기능마다 타임아웃이 달라(API 규약 12장) 각 구현이 만든다. */
@Configuration
@EnableConfigurationProperties({AiProperties.class, FakeVisionProperties.class})
public class AiClientConfig {}
