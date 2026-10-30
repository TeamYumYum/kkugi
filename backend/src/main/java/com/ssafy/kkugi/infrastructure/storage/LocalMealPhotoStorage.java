package com.ssafy.kkugi.infrastructure.storage;

import com.ssafy.kkugi.domain.meal.application.MealPhotoStorage;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.properties.PhotoStorageProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 로컬 개발과 테스트용 사진 저장소(S15P31E101-387). 사진을 디렉터리에 파일로 두고 {@link
 * PhotoStorageProperties.Local#URL_PATH} 아래에서 인증 없이 내려준다. {@code kkugi.storage.photo.type=LOCAL}일
 * 때만 등록되며, 그때만 {@code SecurityConfig}가 그 경로를 연다. 서명이 없으므로 배포에서 쓰지 않는다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "kkugi.storage.photo.type", havingValue = "LOCAL")
public class LocalMealPhotoStorage implements MealPhotoStorage {

    private final Path root;
    private final String publicBaseUrl;

    public LocalMealPhotoStorage(PhotoStorageProperties properties) {
        this.root = properties.local().dirOrDefault().toAbsolutePath().normalize();
        this.publicBaseUrl = stripTrailingSlash(properties.local().publicBaseUrl());
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new UncheckedIOException("로컬 사진 디렉터리를 만들지 못했다: " + root, e);
        }
        log.warn("로컬 사진 저장소를 쓴다. 사진을 인증 없이 내려준다. dir={}", root);
    }

    @Override
    public void store(String key, byte[] content, PhotoFormat format) {
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException e) {
            log.warn("로컬 사진을 저장하지 못했다. key={}", key, e);
            throw new BusinessException(ErrorCode.MEAL_PHOTO_STORAGE_UNAVAILABLE, "사진을 저장하지 못했다");
        }
    }

    @Override
    public String readUrl(String key) {
        return publicBaseUrl + PhotoStorageProperties.Local.URL_PATH + key;
    }

    /** 사진 파일을 두는 디렉터리. {@link LocalPhotoResources}가 이 아래를 내려준다. */
    Path root() {
        return root;
    }

    /** 키를 저장 디렉터리 안의 경로로 바꾼다. 디렉터리 밖을 가리키면 거절한다. */
    Path resolve(String key) {
        Path target = root.resolve(key).normalize();
        if (!target.startsWith(root) || target.equals(root)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "사진 키가 올바르지 않다");
        }
        return target;
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
