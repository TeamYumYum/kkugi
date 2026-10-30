package com.ssafy.kkugi.infrastructure.storage;

import com.ssafy.kkugi.global.properties.PhotoStorageProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** 식사 사진 저장소 설정을 등록한다. 구현은 {@code kkugi.storage.photo.type}으로 하나만 등록된다. */
@Configuration
@EnableConfigurationProperties(PhotoStorageProperties.class)
public class PhotoStorageConfig {}
