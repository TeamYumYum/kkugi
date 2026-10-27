package com.ssafy.kkugi.domain.workout.presentation;

import java.time.Duration;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 운동 그림 PNG를 classpath {@code exercise-images/}에서 그대로 내준다(S15P31E101-264). nginx가 {@code /api/}만
 * Spring으로 넘기므로 경로를 그 아래에 두고, 인증과 온보딩 검사는 다른 API와 같다. 그림을 바꿀 때는 파일 이름을 바꾸므로 길게 캐시한다.
 */
@Configuration
public class ExerciseImageConfig implements WebMvcConfigurer {

    static final String PATH_PREFIX = "/api/v1/exercise-images/";

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler(PATH_PREFIX + "**")
                .addResourceLocations("classpath:/exercise-images/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate());
    }
}
