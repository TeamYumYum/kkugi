package com.ssafy.kkugi.domain.member.presentation.dto.response;

import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.ProfileAvatar;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * 회원 프로필. 온보딩 응답이고 프로필 조회(S15P31E101-34)와 수정도 같은 모양을 쓴다. 온보딩을 마친 회원만 만든다. 몸무게는 시작 체중이다
 * (S15P31E101-237).
 */
public record MemberProfileResponse(
        @Schema(description = "정리된 닉네임", requiredMode = Schema.RequiredMode.REQUIRED)
                String nickname,
        @Schema(description = "건강 목표", requiredMode = Schema.RequiredMode.REQUIRED)
                HealthGoal healthGoal,
        @Schema(description = "성별", requiredMode = Schema.RequiredMode.REQUIRED) Gender gender,
        @Schema(description = "생년월일", requiredMode = Schema.RequiredMode.REQUIRED)
                LocalDate birthDate,
        @Schema(description = "키(cm), 소수 둘째 자리", requiredMode = Schema.RequiredMode.REQUIRED)
                BigDecimal heightCm,
        @Schema(
                        description =
                                "시작 체중(kg), 소수 둘째 자리. 온보딩 때 입력한 값이고 바뀌지 않는다. 현재 몸무게는 GET /api/v1/weight-records/latest",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                BigDecimal startWeightKg,
        @Schema(description = "활동량", requiredMode = Schema.RequiredMode.REQUIRED)
                ActivityLevel activityLevel,
        @Schema(
                        description =
                                "프로필 꾸기 그림. 고르지 않았으면 FRONT. 바꾸려면 PUT /api/v1/members/me/profile/avatar",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                ProfileAvatar avatar,
        @Schema(description = "온보딩을 마친 시각(한국 시간 오프셋)", requiredMode = Schema.RequiredMode.REQUIRED)
                OffsetDateTime onboardedAt) {

    /** 온보딩 시각은 한국 시간으로 저장되어 있다(MemberClock). */
    private static final ZoneOffset SEOUL = ZoneOffset.ofHours(9);

    public static MemberProfileResponse from(Member member) {
        BodyInfo body = member.getProfile().getBodyInfo();
        return new MemberProfileResponse(
                member.getNickname().getValue(),
                member.getProfile().getHealthGoal(),
                body.getGender(),
                body.getBirthDate().getValue(),
                body.getHeight().getValue(),
                body.getWeight().getValue(),
                body.getActivityLevel(),
                member.getProfile().getAvatar(),
                member.getOnboardedAt().atOffset(SEOUL));
    }
}
