package com.ssafy.kkugi.domain.member.presentation.dto.request;

import com.ssafy.kkugi.domain.member.application.ProfileUpdateCommand;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 프로필 수정 요청(REQ-MEMBER-08). 여섯 항목을 모두 받아 통째로 바꾼다. 몸무게는 받지 않는다. 시작 체중은 온보딩 뒤 바뀌지 않고, 현재 몸무게는 체중 기록
 * API로 남긴다(S15P31E101-237). 이전 앱이 {@code weightKg}를 보내도 무시한다. 값의 규칙은 서버가 다시 확인한다(모델 문서 1.1).
 */
public record ProfileUpdateRequest(
        @Schema(
                        description = "닉네임. 앞뒤 공백을 지우고 이어진 공백을 한 칸으로 줄인 뒤 2-12자, 제어 문자 불가",
                        example = "꾸기",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                String nickname,
        @Schema(description = "건강 목표", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                HealthGoal healthGoal,
        @Schema(description = "성별", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                Gender gender,
        @Schema(
                        description = "생년월일. 1900-01-01 이후, 미래가 아니고 한국 시간 오늘 기준 만 14세 이상",
                        example = "1995-05-05",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                LocalDate birthDate,
        @Schema(
                        description = "키(cm). 100 이상 250 이하, 소수 둘째 자리로 반올림해 저장",
                        example = "175.5",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                BigDecimal heightCm,
        @Schema(description = "활동량 다섯 단계", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                ActivityLevel activityLevel) {

    public ProfileUpdateCommand toCommand() {
        return new ProfileUpdateCommand(
                nickname, healthGoal, gender, birthDate, heightCm, activityLevel);
    }
}
