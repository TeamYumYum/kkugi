package com.ssafy.kkugi.domain.meal.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

/** 개인 음식 생성 요청. 영양은 1회 섭취량 기준이고 범위 규칙은 서버의 음식 모델이 확인한다(S15P31E101-656). */
public record MemberFoodCreateRequest(
        @Schema(
                        description = "폰이 생성 화면을 열 때 만든 UUID. 같은 요청을 다시 보낼 때 같은 값을 쓴다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                UUID clientUuid,
        @Schema(
                        description = "음식 이름. 앞뒤 공백을 뺀 뒤 1-50자",
                        example = "할머니 손만두",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                String name,
        @Schema(
                        description = "1회 섭취량(g). 1-5000 정수이며 검색에서 입력 기본 양이 된다",
                        example = "200",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                Integer servingGrams,
        @Schema(
                        description = "1회 섭취량의 칼로리(kcal). 0 이상 정수. 100g당 900kcal를 넘을 수 없다",
                        example = "450",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                Integer kcal,
        @Schema(
                        description = "1회 섭취량의 탄수화물(g). 없으면 0. 소수 첫째 자리로 반올림",
                        example = "55.5",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                BigDecimal carbohydrateG,
        @Schema(
                        description = "1회 섭취량의 단백질(g). 없으면 0",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                BigDecimal proteinG,
        @Schema(
                        description = "1회 섭취량의 지방(g). 없으면 0",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                BigDecimal fatG) {}
