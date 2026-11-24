package com.ssafy.kkugi.global.error;

import com.ssafy.kkugi.domain.meal.application.MealIdempotencyException;
import com.ssafy.kkugi.domain.meal.application.MealVersionConflictException;
import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.domain.meal.presentation.dto.response.MealVersionConflictResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 예외를 {@code ResponseEntity<ApiResponse<Void>>}로 바꾼다.
 *
 * <p><b>D(Spring 홈) 확정 전 초안.</b> 토큰이 없거나 틀린 401과 경로 인가의 403은 보안 필터 단계에서 {@code SecurityConfig}의
 * EntryPoint·AccessDeniedHandler가 같은 모양으로 낸다. 메서드 보안({@code @PreAuthorize})의 403만 컨트롤러 안에서 던져져 이
 * 클래스가 처리한다.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    static final String BINDING_FAILURE_MESSAGE = "형식이 올바르지 않다";

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusiness(BusinessException e) {
        return respond(e.getErrorCode(), e.getMessage());
    }

    @ExceptionHandler(MealException.class)
    public ResponseEntity<ApiResponse<Void>> handleMeal(MealException e) {
        return switch (e) {
            case MealException.EatenAtOutOfRange ignored ->
                    ResponseEntity.status(HttpStatus.BAD_REQUEST)
                            .body(ApiResponse.error("MEAL_EATEN_AT_OUT_OF_RANGE", e.getMessage()));
            case MealException.ItemRequired ignored ->
                    ResponseEntity.status(HttpStatus.BAD_REQUEST)
                            .body(ApiResponse.error("MEAL_ITEM_REQUIRED", e.getMessage()));
            case MealException.PastDayLocked ignored ->
                    ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(ApiResponse.error("MEAL_PAST_DAY_LOCKED", e.getMessage()));
            case MealException.AlreadyDeleted ignored ->
                    ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(ApiResponse.error("MEAL_ALREADY_DELETED", e.getMessage()));
            case MealException.ClientUuidConflict ignored ->
                    ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(ApiResponse.error("MEAL_CLIENT_UUID_CONFLICT", e.getMessage()));
            case MealException.ClientRevisionConflict ignored ->
                    ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(
                                    ApiResponse.error(
                                            "MEAL_CLIENT_REVISION_CONFLICT", e.getMessage()));
            case MealException.PhotoRecognitionConflict ignored ->
                    ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(
                                    ApiResponse.error(
                                            "MEAL_PHOTO_RECOGNITION_CONFLICT", e.getMessage()));
        };
    }

    @ExceptionHandler(MealIdempotencyException.class)
    public ResponseEntity<ApiResponse<Void>> handleMealIdempotency(MealIdempotencyException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(e.code(), e.getMessage()));
    }

    @ExceptionHandler(MealVersionConflictException.class)
    public ResponseEntity<ApiResponse<MealVersionConflictResponse>> handleMealVersionConflict(
            MealVersionConflictException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(
                        ApiResponse.error(
                                "MEAL_VERSION_CONFLICT",
                                e.getMessage(),
                                MealVersionConflictResponse.from(e)));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingHeader(MissingRequestHeaderException e) {
        if ("If-Match".equals(e.getHeaderName())) {
            return respond(ErrorCode.INVALID_INPUT, "If-Match 헤더에 식사 버전이 필요하다");
        }
        return respond(ErrorCode.INVALID_INPUT, ErrorCode.INVALID_INPUT.getMessage());
    }

    /**
     * 형식 변환 실패(바인딩 실패)의 기본 메시지는 Java 타입과 어노테이션 이름을 담은 프레임워크 문장이라 응답에 싣지 않고 고정 문구로 바꾼다(REQ-NF-04).
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidBody(MethodArgumentNotValidException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message;
        if (fieldError == null) {
            message = ErrorCode.INVALID_INPUT.getMessage();
        } else if (fieldError.isBindingFailure()) {
            message = fieldError.getField() + ": " + BINDING_FAILURE_MESSAGE;
        } else {
            message = fieldError.getField() + ": " + fieldError.getDefaultMessage();
        }
        return respond(ErrorCode.INVALID_INPUT, message);
    }

    @ExceptionHandler({
        HandlerMethodValidationException.class,
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class,
        MissingServletRequestPartException.class,
        MultipartException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleInvalidRequest(Exception e) {
        return respond(ErrorCode.INVALID_INPUT, ErrorCode.INVALID_INPUT.getMessage());
    }

    /** multipart 상한({@code spring.servlet.multipart.*})을 넘었다. 컨트롤러에 닿기 전에 난다(RFC 9110 15.5.14). */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleTooLarge(MaxUploadSizeExceededException e) {
        return respond(ErrorCode.CONTENT_TOO_LARGE, ErrorCode.CONTENT_TOO_LARGE.getMessage());
    }

    /** 그 경로가 받지 않는 Content-Type이다. 예: 사진 업로드에 JSON 본문(RFC 9110 15.5.16). */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnsupportedMediaType(
            HttpMediaTypeNotSupportedException e) {
        return respond(
                ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.UNSUPPORTED_MEDIA_TYPE.getMessage());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResource(NoResourceFoundException e) {
        return respond(ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.getMessage());
    }

    /**
     * 메서드 보안({@code @PreAuthorize})의 거부는 컨트롤러 안에서 던져져 필터의 AccessDeniedHandler까지 가지 않는다. 같은 403 모양으로
     * 맞춘다(docs/design/auth.md 6장).
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException e) {
        return respond(ErrorCode.FORBIDDEN, ErrorCode.FORBIDDEN.getMessage());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException e) {
        return respond(ErrorCode.METHOD_NOT_ALLOWED, ErrorCode.METHOD_NOT_ALLOWED.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception e) {
        // 내부 메시지는 응답에 싣지 않는다(정보 노출 방지). 원인은 로그로만 남긴다
        log.error("처리되지 않은 예외", e);
        return respond(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.getMessage());
    }

    private static ResponseEntity<ApiResponse<Void>> respond(ErrorCode errorCode, String message) {
        return ResponseEntity.status(errorCode.getStatus())
                .body(ApiResponse.error(errorCode, message));
    }
}
