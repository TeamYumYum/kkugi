package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeAwarder;
import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeQuery;
import com.ssafy.kkugi.domain.growth.application.GrowthBadge;
import com.ssafy.kkugi.domain.workout.application.WorkoutSessionService;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "Workout")
@RestController
@RequestMapping(value = "/api/v1/workout-sessions", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class WorkoutSessionController {
    private final WorkoutSessionService service;
    private final FirstRecordBadgeAwarder firstRecordBadgeAwarder;
    private final FirstRecordBadgeQuery firstRecordBadgeQuery;

    @Operation(
            operationId = "uploadWorkoutSession",
            summary = "완료 운동 기록 업로드",
            description =
                    "폰이 끝난 운동 기록을 올린다. clientUuid로 멱등하다: 새 기록은 201, 같은 내용의 재전송은 200으로 같은 세션 ID를 돌려준다. newRecords는 이번 저장에서 세운 PR 목록이다. 기준선과 재전송은 빈 목록이다. newBadges는 이 기록으로 받은 첫 기록 뱃지 목록이다. 새 저장과 재전송 모두 같은 목록을 돌려주고, 받은 것이 없으면 빈 목록이다. 누적 뱃지는 담지 않고 푸시로 알린다. 마일스톤 뱃지는 판정을 거쳐 나중에 정해지므로 담기지 않는다. 백그라운드 전송은 네트워크 오류·429·500·502·503·504만 자동 재시도하고 4xx는 재시도하지 않는다. 최초 저장 경합은 500으로 나가며 재전송하면 200으로 판정된다. 오류: INVALID_INPUT(400) 본문 구조·수치·시각·완료 세트·없는 종목, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_SESSION_CONTENT_CONFLICT(409) 같은 ID의 다른 내용, WORKOUT_SESSION_DELETED(409) 삭제된 ID, WORKOUT_SESSION_CLIENT_UUID_CONFLICT(409) 다른 회원의 ID, WORKOUT_SCHEDULE_ALREADY_COMPLETED(409) 이미 완료된 일정.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "201",
            description = "새로 저장했다. Location에 서버 세션 주소가 있다",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "같은 ID·같은 내용이 이미 저장되어 있다",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "401",
            description = "UNAUTHORIZED: 인증 필요",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "403",
            description = "MEMBER_NOT_ONBOARDED: 온보딩 필요",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "409",
            description =
                    "WORKOUT_SESSION_CONTENT_CONFLICT 또는 WORKOUT_SESSION_DELETED 또는 WORKOUT_SESSION_CLIENT_UUID_CONFLICT 또는 WORKOUT_SCHEDULE_ALREADY_COMPLETED",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @PostMapping
    public ResponseEntity<ApiResponse<WorkoutSessionUploadResponse>> upload(
            @Valid @RequestBody WorkoutSessionUploadRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        var data = request.toData();
        var result = service.store(member.memberId(), request.clientUuid(), data);
        // 새 저장과 재전송은 같은 목록을 돌려준다(플랜 D5). 충돌·삭제·다른 회원의 ID는 저장하지 않은 요청이므로 지급도 조회도 하지 않는다
        List<GrowthBadge> newBadges =
                switch (result.status()) {
                    case CREATED, REPLAY ->
                            firstRecordBadges(member.memberId(), result.createdAt());
                    case CONTENT_CONFLICT, DELETED, OWNER_MISMATCH -> List.of();
                };
        var body =
                ApiResponse.ok(
                        WorkoutSessionUploadResponse.from(
                                result, request.clientUuid(), data.totalVolumeKg(), newBadges));
        return switch (result.status()) {
            case CREATED ->
                    ResponseEntity.created(
                                    URI.create("/api/v1/workout-sessions/" + result.sessionId()))
                            .body(body);
            case REPLAY -> ResponseEntity.ok(body);
            case CONTENT_CONFLICT ->
                    throw new BusinessException(ErrorCode.WORKOUT_SESSION_CONTENT_CONFLICT);
            case DELETED -> throw new BusinessException(ErrorCode.WORKOUT_SESSION_DELETED);
            case OWNER_MISMATCH ->
                    throw new BusinessException(ErrorCode.WORKOUT_SESSION_CLIENT_UUID_CONFLICT);
        };
    }

    /**
     * 이 운동 기록으로 받은 첫 기록 뱃지를 돌려준다. 저장 트랜잭션이 끝난 뒤에 부르고 여기서 트랜잭션을 열지 않는다. 지급기는 트랜잭션 밖 호출을
     * 전제한다(ADR-0008).
     *
     * <p>먼저 첫 기록 지급을 시도한다. 지급기는 지급한 뱃지를 돌려주지 않고, 응답은 획득 사실을 조회해 만든다. 그래서 Growth 이벤트 핸들러가 먼저 지급했어도
     * 응답이 같다(S15P31E101-790 플랜 D5). 누적 뱃지는 Growth 이벤트 핸들러가 지급하고 푸시로 알린다(플랜 D6).
     *
     * <p>지급 시도나 조회가 실패해도 업로드 응답은 정상으로 나간다. 기록은 이미 커밋됐으므로 뱃지 때문에 저장이 실패한 것처럼 보이면 안 된다(플랜 D2). 지급기는
     * 미지급 조회나 지급 저장에 실패하면 예외를 던진다. 그때는 조회하지 않고 빈 목록을 돌려준다. 조회하면 Growth 이벤트 핸들러와의 순서에 따라 응답이 달라지기
     * 때문이다. 놓친 지급은 Growth 이벤트 핸들러가 다시 전달받아 준다.
     */
    private List<GrowthBadge> firstRecordBadges(Long memberId, LocalDateTime sessionCreatedAt) {
        try {
            firstRecordBadgeAwarder.award(memberId, "WORKOUT");
        } catch (RuntimeException e) {
            log.error("운동 기록을 저장한 뒤 첫 기록 뱃지 지급에 실패했다. 기록은 저장되어 있다. memberId={}", memberId, e);
            return List.of();
        }
        try {
            return firstRecordBadgeQuery.earnedSince(memberId, "WORKOUT", sessionCreatedAt);
        } catch (RuntimeException e) {
            log.error("운동 기록을 저장한 뒤 첫 기록 뱃지 조회에 실패했다. 기록은 저장되어 있다. memberId={}", memberId, e);
            return List.of();
        }
    }
}
