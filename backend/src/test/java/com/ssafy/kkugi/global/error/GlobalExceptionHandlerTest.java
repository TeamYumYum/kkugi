package com.ssafy.kkugi.global.error;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.global.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

// 공통 응답 모양(ApiResponse)과 예외 → 상태 코드 변환을 테스트 전용 컨트롤러로 확인한다.
@WebMvcTest(GlobalExceptionHandlerTest.ProbeController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandlerTest.ProbeController.class)
class GlobalExceptionHandlerTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void okWrapsData() throws Exception {
        mockMvc.perform(get("/probe/ok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("pong"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void businessExceptionUsesErrorCodeStatus() throws Exception {
        mockMvc.perform(get("/probe/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.message").value(ErrorCode.NOT_FOUND.getMessage()));
    }

    @Test
    void validationFailureIsInvalidInput() throws Exception {
        mockMvc.perform(
                        post("/probe/validate")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.message").value(startsWith("name")));
    }

    // 형식 변환 실패의 기본 메시지는 Java 타입·어노테이션 이름을 담으므로 고정 문구로 바꾼다(REQ-NF-04)
    @Test
    void bindingFailureHidesJavaTypeNames() throws Exception {
        mockMvc.perform(get("/probe/query").param("date", "2026-02-30"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.message").value("date: 형식이 올바르지 않다"))
                .andExpect(jsonPath("$.error.message").value(not(containsString("java"))));
    }

    @Test
    void malformedBodyIsInvalidInput() throws Exception {
        mockMvc.perform(
                        post("/probe/validate")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    void unexpectedExceptionHidesInternalMessage() throws Exception {
        mockMvc.perform(get("/probe/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                .andExpect(
                        jsonPath("$.error.message").value(ErrorCode.INTERNAL_ERROR.getMessage()));
    }

    @Test
    void uploadOverLimitIsContentTooLarge() throws Exception {
        mockMvc.perform(get("/probe/too-large"))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.error.code").value("CONTENT_TOO_LARGE"));
    }

    @Test
    void unsupportedContentTypeIsUnsupportedMediaType() throws Exception {
        mockMvc.perform(post("/probe/upload").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.error.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void missingPartIsInvalidInput() throws Exception {
        mockMvc.perform(multipart("/probe/upload").param("other", "1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @ParameterizedTest
    @CsvSource({
        "EATEN_AT_OUT_OF_RANGE, 400, MEAL_EATEN_AT_OUT_OF_RANGE, 식사한 시각은 오늘 0시부터 지금까지만 정할 수 있다",
        "ITEM_REQUIRED, 400, MEAL_ITEM_REQUIRED, 식사에는 음식이 하나 이상 있어야 한다",
        "PAST_DAY_LOCKED, 409, MEAL_PAST_DAY_LOCKED, 지난 날짜의 식사는 고치거나 지울 수 없다",
        "ALREADY_DELETED, 409, MEAL_ALREADY_DELETED, 이미 지운 식사다",
        "CLIENT_UUID_CONFLICT, 409, MEAL_CLIENT_UUID_CONFLICT, 다른 회원이 이미 쓴 식사 UUID다",
        "CLIENT_REVISION_CONFLICT, 409, MEAL_CLIENT_REVISION_CONFLICT, 같은 저장 순번으로 다른 내용을 보냈다"
    })
    void mealExceptionUsesPublicStatusCodeAndMessage(
            String path, int status, String code, String message) throws Exception {
        mockMvc.perform(get("/probe/meal/" + path))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.code").value(code))
                .andExpect(jsonPath("$.error.message").value(message));
    }

    record ProbeRequest(@NotBlank String name) {}

    record ProbeQuery(@NotNull @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate date) {}

    @RestController
    static class ProbeController {

        @GetMapping("/probe/ok")
        ResponseEntity<ApiResponse<String>> ok() {
            return ResponseEntity.ok(ApiResponse.ok("pong"));
        }

        @GetMapping("/probe/not-found")
        ResponseEntity<ApiResponse<String>> notFound() {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }

        @PostMapping("/probe/validate")
        ResponseEntity<ApiResponse<String>> validate(@Valid @RequestBody ProbeRequest request) {
            return ResponseEntity.ok(ApiResponse.ok(request.name()));
        }

        @GetMapping("/probe/too-large")
        ResponseEntity<ApiResponse<String>> tooLarge() {
            throw new MaxUploadSizeExceededException(10L * 1024 * 1024);
        }

        @PostMapping(value = "/probe/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        ResponseEntity<ApiResponse<String>> upload(@RequestPart("image") MultipartFile image) {
            return ResponseEntity.ok(ApiResponse.ok(image.getOriginalFilename()));
        }

        @GetMapping("/probe/query")
        ResponseEntity<ApiResponse<String>> query(@Valid @ModelAttribute ProbeQuery query) {
            return ResponseEntity.ok(ApiResponse.ok(query.date().toString()));
        }

        @GetMapping("/probe/meal/EATEN_AT_OUT_OF_RANGE")
        ResponseEntity<ApiResponse<String>> eatenAtOutOfRange() {
            throw new MealException.EatenAtOutOfRange();
        }

        @GetMapping("/probe/meal/ITEM_REQUIRED")
        ResponseEntity<ApiResponse<String>> itemRequired() {
            throw new MealException.ItemRequired();
        }

        @GetMapping("/probe/meal/PAST_DAY_LOCKED")
        ResponseEntity<ApiResponse<String>> pastDayLocked() {
            throw new MealException.PastDayLocked();
        }

        @GetMapping("/probe/meal/ALREADY_DELETED")
        ResponseEntity<ApiResponse<String>> alreadyDeleted() {
            throw new MealException.AlreadyDeleted();
        }

        @GetMapping("/probe/meal/CLIENT_UUID_CONFLICT")
        ResponseEntity<ApiResponse<String>> clientUuidConflict() {
            throw new MealException.ClientUuidConflict();
        }

        @GetMapping("/probe/meal/CLIENT_REVISION_CONFLICT")
        ResponseEntity<ApiResponse<String>> clientRevisionConflict() {
            throw new MealException.ClientRevisionConflict();
        }

        @GetMapping("/probe/boom")
        ResponseEntity<ApiResponse<String>> boom() {
            throw new IllegalStateException("internal detail");
        }
    }
}
