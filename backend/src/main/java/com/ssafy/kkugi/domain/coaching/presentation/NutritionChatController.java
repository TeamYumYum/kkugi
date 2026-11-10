package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.NutritionChatGateway;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;

@RestController
@Tag(name = "Coaching")
@RequestMapping("/api/v1/coaching/chat")
public class NutritionChatController {
    private final NutritionChatGateway gateway;
    private final JsonMapper json;

    public NutritionChatController(NutritionChatGateway gateway, JsonMapper json) {
        this.gateway = gateway;
        this.json = json;
    }

    /** Error bodies must explicitly select JSON even if the caller accepts only SSE. */
    @ExceptionHandler(BusinessException.class)
    public org.springframework.http.ResponseEntity<
                    com.ssafy.kkugi.global.response.ApiResponse<Void>>
            businessError(BusinessException e) {
        return org.springframework.http.ResponseEntity.status(e.getErrorCode().getStatus())
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(com.ssafy.kkugi.global.response.ApiResponse.error(e.getErrorCode()));
    }

    @ExceptionHandler({
        org.springframework.web.bind.MethodArgumentNotValidException.class,
        org.springframework.http.converter.HttpMessageNotReadableException.class
    })
    public org.springframework.http.ResponseEntity<
                    com.ssafy.kkugi.global.response.ApiResponse<Void>>
            invalidInput(Exception e) {
        return org.springframework.http.ResponseEntity.badRequest()
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(com.ssafy.kkugi.global.response.ApiResponse.error(ErrorCode.INVALID_INPUT));
    }

    @Operation(
            operationId = "streamNutritionChat",
            summary = "영양 질문과 근거 답변 스트림",
            description =
                    "로그인·온보딩한 회원만 호출한다. claim·done·error SSE 이벤트다. 대화를 저장하지 않는다. 전체 기한 120초."
                            + " 첫 프레임 전 오류: INVALID_INPUT(400), UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), RAG_NOT_READY(503), CHAT_TIMEOUT(504), STREAM_INTERRUPTED(502)."
                            + " 전송 시작 후 오류는 error 이벤트다. 입력과 답변을 자동 재전송하지 않는다.")
    @ApiResponse(
            responseCode = "200",
            description = "검증된 claim, 단일 done 또는 error",
            content =
                    @Content(
                            mediaType = "text/event-stream",
                            schema = @Schema(implementation = NutritionChatEvent.class)))
    @ApiResponse(
            responseCode = "400",
            description = "입력 오류",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema =
                                    @Schema(
                                            implementation =
                                                    com.ssafy.kkugi.global.response.ApiResponse
                                                            .class)))
    @ApiResponse(
            responseCode = "502",
            description = "검증 또는 연결 실패",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema =
                                    @Schema(
                                            implementation =
                                                    com.ssafy.kkugi.global.response.ApiResponse
                                                            .class)))
    @PostMapping(value = "/stream", consumes = "application/json", produces = "text/event-stream")
    public void stream(
            @Valid @RequestBody NutritionChatRequest body,
            HttpServletRequest request,
            HttpServletResponse response) {
        var question = body.question().replaceAll("(?U)^\\s+|\\s+$", "");
        if (question.isEmpty() || question.codePointCount(0, question.length()) > 1000)
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Accel-Buffering", "no");
        var async = request.startAsync(request, response);
        async.setTimeout(121_000);
        new NutritionChatStream(async, response, json).start(gateway, question);
    }
}
