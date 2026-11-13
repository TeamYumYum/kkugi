package com.ssafy.kkugi.domain.meal.presentation;

import com.ssafy.kkugi.domain.meal.application.MealPhotoRecognitionService;
import com.ssafy.kkugi.domain.meal.application.PhotoRecognitionResult;
import com.ssafy.kkugi.domain.meal.presentation.dto.response.MealPhotoRecognitionResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.net.URI;
import lombok.RequiredArgsConstructor;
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
 * <p>사진은 응답의 {@code photoUrl}(GET presigned URL)로 저장소에서 직접 받는다(S15P31E101-387).
 */
@Tag(name = "Meal")
@RestController
@RequestMapping(MealPhotoRecognitionController.PATH)
@RequiredArgsConstructor
public class MealPhotoRecognitionController {

    static final String PATH = "/api/v1/food-recognitions";

    private final MealPhotoRecognitionService service;

    @Operation(
            operationId = "recognizeMealPhoto",
            summary = "식사 사진 인식",
            description =
                    "사진을 인식해 음식이 있는 영역과 영역마다 그 음식의 대안 후보를 최대 3개 돌려주고, 사진과 결과를 보관한다."
                            + " 음식 상자를 둘 이상 찾으면 상자마다 영역 하나이고 최대 6개다. 그렇지 않으면 사진 전체가 영역 하나다."
                            + " 인식이 실패하거나 시간이 지나도 201이며 status가 FAILED이고 후보가 없다. 이때 회원은 음식을 검색해 기록하고 사진은 그 식사에 남는다."
                            + " 사진은 multipart/form-data의 image 파트로 보낸다. JPEG·PNG·WebP, 10MB 이하."
                            + " 사진에 든 촬영 위치(GPS)는 지우고 보관한다. 회전 정보는 EXIF를 해석할 수 있으면 남기고, 해석할 수 없으면 EXIF 블록과 함께 빠진다."
                            + " 오류: INVALID_INPUT(400) image 파트가 없거나 빈 파일, CONTENT_TOO_LARGE(413) 10MB 초과,"
                            + " UNSUPPORTED_MEDIA_TYPE(415) JPEG·PNG·WebP가 아니거나 파일 구조를 읽을 수 없는 사진, multipart가 아닌 요청,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원,"
                            + " MEAL_PHOTO_STORAGE_UNAVAILABLE(503) 사진 저장소에 쓰지 못함. 사진 인식이 남지 않으므로 다시 보낸다")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "201",
            description = "사진 인식을 만들었다. Location 헤더에 사진 인식 주소가 있다")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<MealPhotoRecognitionResponse>> recognize(
            @Parameter(description = "식사 사진. JPEG·PNG·WebP, 10MB 이하") @RequestPart("image")
                    MultipartFile image,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member)
            throws IOException {
        PhotoRecognitionResult result = service.recognize(member.memberId(), image.getBytes());
        return ResponseEntity.created(URI.create(PATH + "/" + result.recognition().getId()))
                .body(ApiResponse.ok(response(result)));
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
        return ResponseEntity.ok(
                ApiResponse.ok(response(service.get(member.memberId(), recognitionId))));
    }

    private static MealPhotoRecognitionResponse response(PhotoRecognitionResult result) {
        return MealPhotoRecognitionResponse.from(result.recognition(), result.photoUrl());
    }
}
