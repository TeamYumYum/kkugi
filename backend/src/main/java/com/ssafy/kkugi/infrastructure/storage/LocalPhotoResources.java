package com.ssafy.kkugi.infrastructure.storage;

import com.ssafy.kkugi.global.properties.PhotoStorageProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 로컬 사진 저장소의 파일을 {@link PhotoStorageProperties.Local#URL_PATH} 아래에서 내려준다(S15P31E101-387). 저장소와 떼어 둔
 * 것은 MVC 슬라이스 테스트가 이 설정만 읽어도 기동하게 하려는 것이다. 저장소가 없으면 아무것도 등록하지 않는다.
 */
@Component
@ConditionalOnProperty(name = "kkugi.storage.photo.type", havingValue = "LOCAL")
@RequiredArgsConstructor
class LocalPhotoResources implements WebMvcConfigurer {

    private final ObjectProvider<LocalMealPhotoStorage> storage;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 경로 밖으로 나가는 요청(..)은 Spring의 리소스 처리기가 거절한다
        storage.ifAvailable(
                local ->
                        registry.addResourceHandler(PhotoStorageProperties.Local.URL_PATH + "**")
                                .addResourceLocations(local.root().toUri().toString()));
    }
}
