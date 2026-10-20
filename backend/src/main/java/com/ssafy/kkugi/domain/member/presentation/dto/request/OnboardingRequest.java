package com.ssafy.kkugi.domain.member.presentation.dto.request;

import com.ssafy.kkugi.domain.member.application.OnboardingCommand;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 온보딩 요청(REQ-MEMBER-05, Q-MEMBER-04). 일곱 항목이 모두 필수다. 값의 규칙은 서버가 다시 확인한다(모델 문서 1.1). */
public record OnboardingRequest(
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
        @Schema(
                        description = "몸무게(kg). 20 이상 300 이하, 소수 둘째 자리로 반올림해 저장",
                        example = "70",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                BigDecimal weightKg,
        @Schema(description = "활동량 다섯 단계", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                ActivityLevel activityLevel) {

    public OnboardingCommand toCommand() {
        return new OnboardingCommand(
                nickname, healthGoal, gender, birthDate, heightCm, weightKg, activityLevel);
    }
}
