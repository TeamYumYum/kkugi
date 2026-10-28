package com.ssafy.kkugi.domain.meal.presentation;

import com.ssafy.kkugi.domain.meal.application.MealPhotoRecognitionService;
import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.presentation.dto.response.MealPhotoRecognitionResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 식사 사진 인식과 사진 조회(REQ-MEAL-01·02·12). 로그인한 회원 자신의 사진 인식만 다룬다(REQ-NF-02).
 *
 * <p>사진 조회는 이미지 바이트를 그대로 돌려주고 오류만 {@code ApiResponse}로 포장한다(API 규약 4장의 예외, 플랜 D10).
 */
@Tag(name = "Meal")
@RestController
@RequestMapping(MealPhotoRecognitionController.PATH)
@RequiredArgsConstructor
public class MealPhotoRecognitionController {

    static final String PATH = "/api/v1/food-recognitions";

    /** 회원이 바뀐 뒤 브라우저 캐시가 다른 회원의 사진을 재사용하지 않도록 저장하지 않는다. */
    static final CacheControl PHOTO_CACHE = CacheControl.noStore().cachePrivate();

    private final MealPhotoRecognitionService service;

    /** 사진 인식의 사진 주소. 응답의 {@code photoUrl}이다. */
    public static String photoPath(long recognitionId) {
        return PATH + "/" + recognitionId + "/photo";
    }

    @Operation(
            operationId = "recognizeMealPhoto",
            summary = "식사 사진 인식",
            description =
                    "사진을 인식해 사진에서 찾은 서로 다른 음식 후보를 최대 3개 돌려주고, 사진과 결과를 보관한다."
                            + " 인식이 실패하거나 시간이 지나도 201이며 status가 FAILED이고 후보가 없다. 이때 회원은 음식을 검색해 기록하고 사진은 그 식사에 남는다."
                            + " 사진은 multipart/form-data의 image 파트로 보낸다. JPEG·PNG·WebP, 10MB 이하."
                            + " 사진에 든 촬영 위치(GPS)는 지우고 보관한다. 회전 정보는 EXIF를 해석할 수 있으면 남기고, 해석할 수 없으면 EXIF 블록과 함께 빠진다."
                            + " 오류: INVALID_INPUT(400) image 파트가 없거나 빈 파일, CONTENT_TOO_LARGE(413) 10MB 초과,"
                            + " UNSUPPORTED_MEDIA_TYPE(415) JPEG·PNG·WebP가 아니거나 파일 구조를 읽을 수 없는 사진, multipart가 아닌 요청,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "201",
            description = "사진 인식을 만들었다. Location 헤더에 사진 인식 주소가 있다")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<MealPhotoRecognitionResponse>> recognize(
            @Parameter(description = "식사 사진. JPEG·PNG·WebP, 10MB 이하") @RequestPart("image")
                    MultipartFile image,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member)
            throws IOException {
        MealPhotoRecognition recognition = service.recognize(member.memberId(), image.getBytes());
        return ResponseEntity.created(URI.create(PATH + "/" + recognition.getId()))
                .body(ApiResponse.ok(MealPhotoRecognitionResponse.from(recognition)));
    }

    @Operation(
            operationId = "getMealPhotoRecognition",
            summary = "사진 인식 조회",
            description =
                    "자기 사진 인식을 다시 읽는다. 인식할 때 받은 응답과 같다."
                            + " 오류: NOT_FOUND(404) 없거나 다른 회원의 사진 인식, MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @GetMapping("/{recognitionId}")
    public ResponseEntity<ApiResponse<MealPhotoRecognitionResponse>> get(
            @Parameter(description = "사진 인식 ID") @PathVariable long recognitionId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        MealPhotoRecognition recognition = service.get(member.memberId(), recognitionId);
        return ResponseEntity.ok(ApiResponse.ok(MealPhotoRecognitionResponse.from(recognition)));
    }

    @Operation(
            operationId = "getMealPhoto",
            summary = "식사 사진 조회",
            description =
                    "자기 사진 인식의 사진 바이트를 돌려준다. ApiResponse로 포장하지 않으며 Content-Type은 사진 형식(image/jpeg·png·webp)이다."
                            + " Cache-Control: private, no-store로 브라우저 저장을 막는다."
                            + " 오류는 ApiResponse JSON이다: NOT_FOUND(404) 없거나 다른 회원의 사진 인식,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "사진 바이트",
            content = {
                @Content(
                        mediaType = "image/jpeg",
                        schema = @Schema(type = "string", format = "binary")),
                @Content(
                        mediaType = "image/png",
                        schema = @Schema(type = "string", format = "binary")),
                @Content(
                        mediaType = "image/webp",
                        schema = @Schema(type = "string", format = "binary"))
            })
    @GetMapping("/{recognitionId}/photo")
    public ResponseEntity<byte[]> photo(
            @Parameter(description = "사진 인식 ID") @PathVariable long recognitionId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        MealPhoto photo = service.photo(member.memberId(), recognitionId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(photo.getFormat().getMediaType()))
                .contentLength(photo.getSizeBytes())
                .cacheControl(PHOTO_CACHE)
                .body(photo.getContent());
    }
}
