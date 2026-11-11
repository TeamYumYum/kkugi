package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.DiscomfortArea;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Experience;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.SessionLength;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Style;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/** AI 루틴 추천 설문(REQ-WORKOUT-01 설문 표). 범위와 길이만 검사한다. 중복, 집중·제외 겹침, 직접 입력의 짝, 부위의 후보는 서비스가 검사한다. */
@Schema(name = "AiRoutineRecommendationRequest")
public record AiRoutineRecommendationRequest(
        @Schema(description = "주당 운동 횟수. 1-7", requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                @Min(1)
                @Max(7)
                Integer timesPerWeek,
        @Schema(description = "운동 방식. ANY는 상관없음", requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                Style style,
        @Schema(
                        description = "목표. CUSTOM이면 goalNote가 있다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                Goal goal,
        @Schema(
                        description = "목표 직접 입력. 30자. goal이 CUSTOM일 때만 공백이 아닌 값을 보낸다",
                        nullable = true,
                        maxLength = 30)
                @Size(max = 30)
                String goalNote,
        @Schema(description = "집중할 부위. 없으면 빈 배열이나 생략. 같은 부위를 두 번 보내지 않는다", nullable = true)
                List<@NotNull BodyPart> focusBodyParts,
        @Schema(description = "빼고 싶은 부위. 집중할 부위와 겹치지 않는다", nullable = true)
                List<@NotNull BodyPart> excludedBodyParts,
        @Schema(description = "통증이나 불편한 곳. CUSTOM이면 discomfortNote가 있다", nullable = true)
                List<@NotNull DiscomfortArea> discomfortAreas,
        @Schema(
                        description =
                                "불편한 곳 직접 입력. 30자. discomfortAreas에 CUSTOM이 있을 때만 공백이 아닌 값을 보낸다",
                        nullable = true,
                        maxLength = 30)
                @Size(max = 30)
                String discomfortNote,
        @Schema(description = "한 번의 운동 시간", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                SessionLength sessionLength,
        @Schema(description = "운동 경력", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                Experience experience,
        @Schema(description = "자유 입력. 200자", nullable = true, maxLength = 200) @Size(max = 200)
                String freeText,
        @Schema(
                        description = "현재 체중(kg). 20-300. 앱이 최근 체중을 넣고, 없으면 생략해 프로필의 시작 체중을 쓴다",
                        nullable = true,
                        minimum = "20",
                        maximum = "300")
                @DecimalMin("20")
                @DecimalMax("300")
                BigDecimal weightKg) {

    /** 목록이 없으면 빈 목록이다. */
    Survey toSurvey() {
        return new Survey(
                timesPerWeek,
                style,
                goal,
                goalNote,
                listOf(focusBodyParts),
                listOf(excludedBodyParts),
                listOf(discomfortAreas),
                discomfortNote,
                sessionLength,
                experience,
                freeText);
    }

    private static <T> List<T> listOf(List<T> values) {
        return values == null ? List.of() : values;
    }
}
