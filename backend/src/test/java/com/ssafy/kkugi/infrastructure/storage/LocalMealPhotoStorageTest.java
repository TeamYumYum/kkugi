package com.ssafy.kkugi.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.meal.application.MealPhotoStorage;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

// 플랜 T12·T14. 테스트 설정은 로컬 저장소를 쓴다(src/test/resources/application.yml, S15P31E101-387).
@SpringBootTest
@AutoConfigureMockMvc
class LocalMealPhotoStorageTest {

    private static final String KEY = "meal-photos/2026/10/local-test.jpeg";

    @Autowired private MockMvc mockMvc;
    @Autowired private MealPhotoStorage storage;

    // T12
    @Test
    void storesFileAndServesWithoutAuth() throws Exception {
        byte[] photo = PhotoFixtures.jpeg();

        storage.store(KEY, photo, PhotoFormat.JPEG);

        assertThat(storage).isInstanceOf(LocalMealPhotoStorage.class);
        assertThat(Files.readAllBytes(Path.of("build/test-photos", KEY))).isEqualTo(photo);
        String url = storage.readUrl(KEY);
        assertThat(url).isEqualTo("http://localhost/api/local-photos/" + KEY);
        mockMvc.perform(get("/api/local-photos/" + KEY))
                .andExpect(status().isOk())
                .andExpect(content().bytes(photo));
    }

    // T14
    @Test
    void rejectsPathTraversal() throws Exception {
        LocalMealPhotoStorage local = (LocalMealPhotoStorage) storage;

        assertThatThrownBy(
                        () ->
                                local.store(
                                        "../outside.jpeg", PhotoFixtures.jpeg(), PhotoFormat.JPEG))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
        assertThat(Files.exists(Path.of("build/outside.jpeg"))).isFalse();
        mockMvc.perform(get("/api/local-photos/../application.yml"))
                .andExpect(status().is4xxClientError());
        mockMvc.perform(get("/api/local-photos/%2e%2e/%2e%2e/build.gradle"))
                .andExpect(status().is4xxClientError());
    }
}
