package com.ssafy.kkugi.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.meal.application.MealPhotoStorage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// 플랜 T13. 배포와 같은 S3 설정이면 S3 저장소만 등록되고 로컬 사진 경로는 열리지 않는다(S15P31E101-387).
// 테스트 설정(LOCAL)을 덮어 띄운다. 자격 증명 확인을 피하려고 S3 저장소 빈은 대역으로 바꾼다.
@SpringBootTest(properties = "kkugi.storage.photo.type=S3")
@AutoConfigureMockMvc
class PhotoStorageSelectionTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ApplicationContext context;
    @MockitoBean private S3MealPhotoStorage s3;

    // T13
    @Test
    void defaultIsS3AndLocalPathClosed() throws Exception {
        assertThat(context.getBeansOfType(MealPhotoStorage.class))
                .containsOnlyKeys("s3MealPhotoStorage");
        assertThat(context.getBeanNamesForType(LocalMealPhotoStorage.class)).isEmpty();
        mockMvc.perform(get("/api/local-photos/meal-photos/2026/10/a.jpeg"))
                .andExpect(status().isUnauthorized());
    }
}
