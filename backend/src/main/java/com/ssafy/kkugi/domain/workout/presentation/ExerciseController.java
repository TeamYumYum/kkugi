package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.ExerciseService;
import com.ssafy.kkugi.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Workout")
@RestController
@RequestMapping("/api/v1/exercises")
@RequiredArgsConstructor
public class ExerciseController {

    private final ExerciseService exerciseService;

    /** 운동 목록 검색(REQ-WORKOUT-04). 제공 중인 운동만 한국어 이름순으로 돌려준다. */
    @Operation(
            summary = "운동 목록 검색",
            description =
                    "제공 중인 운동을 한국어 이름순으로 돌려준다. 검색어는 한국어·영어 이름의 일부이고, 부위와 함께 주면 둘 다 맞는 운동만 나온다."
                            + " 오류: INVALID_INPUT(400) 모르는 bodyPart, page가 0-10000 밖, size가 1-100 밖,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @GetMapping
    public ResponseEntity<ApiResponse<ExercisePageResponse>> search(
            @Valid @ParameterObject @ModelAttribute ExerciseSearchRequest request) {
        ExercisePageResponse response =
                ExercisePageResponse.from(
                        exerciseService.search(
                                request.keyword(),
                                request.bodyPart(),
                                request.page(),
                                request.size()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
