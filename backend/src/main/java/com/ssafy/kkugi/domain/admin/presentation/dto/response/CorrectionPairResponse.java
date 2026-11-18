package com.ssafy.kkugi.domain.admin.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.application.CorrectionPairView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 검수 목록의 쌍 하나(REQ-ADMIN-02·03·16). 회원 ID, 식사 ID, 닉네임, 이메일은 싣지 않는다(Q-ADMIN-02). 상세는 이 항목에 검수 결과를 더한
 * {@link CorrectionPairDetailResponse}다.
 */
public record CorrectionPairResponse(
        @Schema(
                        description = "사진 인식 ID. 쌍을 가리키는 식별자다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "42")
                long photoRecognitionId,
        @Schema(
                        description = "인식 시각(한국 시간, +09:00)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-20T12:31:05+09:00")
                OffsetDateTime recognizedAt,
        @Schema(description = "예측한 모델", requiredMode = Schema.RequiredMode.REQUIRED) Model model,
        @Schema(
                        description = "모델의 원본 후보. 순위 차례이며 1개 이상이다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<Candidate> candidates,
        @Schema(description = "회원이 저장한 지금 항목. 저장한 차례다", requiredMode = Schema.RequiredMode.REQUIRED)
                List<Item> items,
        @Schema(
                        description =
                                "회원이 인식 결과의 음식을 고쳤는지. 후보의 음식을 바꿨거나, 고르지 않은 후보가 있거나, 후보에 없는 음식을"
                                        + " 더했으면 true다. 양만 바꿨으면 false다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                boolean corrected,
        @Schema(
                        description = "식사한 시각(한국 시간, +09:00)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-20T12:30:00+09:00")
                OffsetDateTime eatenAt,
        @Schema(
                        description = "식사 구분",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        allowableValues = {"BREAKFAST", "LUNCH", "DINNER", "SNACK"})
                String mealType,
        @Schema(description = "회원이 식사를 지웠는지", requiredMode = Schema.RequiredMode.REQUIRED)
                boolean deleted,
        @Schema(
                        description =
                                "위치 정보를 지운 사진을 읽는 주소(S3 GET presigned URL). 인증 헤더 없이 GET 하며, 유효 시간(10분)이 지나면 상세를 다시"
                                        + " 불러 새 주소를 받는다. S3로 옮기기 전에 저장된 사진이면 null이다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example =
                                "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/meal-photos/2026/10/0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90.jpeg?X-Amz-Expires=600&X-Amz-Signature=...")
                String photoUrl) {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Schema(name = "CorrectionPairModelResponse")
    public record Model(
            @Schema(
                            description = "모델 이름. 외부 서비스면 그 서비스를 구분하는 이름",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "nyamnyam-vision")
                    String name,
            @Schema(
                            description = "모델 버전",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "3")
                    String version) {}

    @Schema(name = "CorrectionPairCandidateResponse")
    public record Candidate(
            @Schema(
                            description = "후보가 속한 인식 영역 번호(1부터). 사진 전체 영역은 1이다",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "1")
                    int regionNo,
            @Schema(description = "영역 안의 순위. 1이 가장 높다", requiredMode = Schema.RequiredMode.REQUIRED)
                    int rank,
            @Schema(description = "음식 이름", requiredMode = Schema.RequiredMode.REQUIRED)
                    String foodName,
            @Schema(
                            description = "음식 목록의 음식 ID. 목록에 없는 음식이면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Long foodId,
            @Schema(
                            description = "추정한 양(그램). 목록에 없는 음식은 0",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    int grams,
            @Schema(
                            description = "모델의 신뢰도. 0-1",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0.81")
                    BigDecimal confidence,
            @Schema(
                            description = "모델이 예측한 클래스 코드. 재학습 라벨을 모델 클래스에 잇는 데 쓴다",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "01011001")
                    String modelFoodCode) {}

    @Schema(name = "CorrectionPairItemResponse")
    public record Item(
            @Schema(description = "음식 이름", requiredMode = Schema.RequiredMode.REQUIRED)
                    String foodName,
            @Schema(
                            description = "음식 목록의 음식 ID. 목록에 없는 음식이면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Long foodId,
            @Schema(
                            description = "회원이 만든 개인 음식인지. 학습 데이터셋은 개인 음식을 라벨로 쓰지 않는다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    boolean personalFood,
            @Schema(
                            description = "양(그램). 목록에 없는 음식은 0",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    int grams,
            @Schema(
                            description = "이 항목이 온 후보의 영역 번호. 후보에 없던 음식이면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer candidateRegionNo,
            @Schema(
                            description = "이 항목이 온 후보의 영역 안 순위. 후보에 없던 음식이면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer candidateRank) {}

    public static CorrectionPairResponse from(CorrectionPairView pair) {
        return new CorrectionPairResponse(
                pair.photoRecognitionId(),
                seoul(pair.recognizedAt()),
                new Model(pair.modelName(), pair.modelVersion()),
                pair.candidates().stream()
                        .map(
                                c ->
                                        new Candidate(
                                                c.regionNo(),
                                                c.rank(),
                                                c.foodName(),
                                                c.foodId(),
                                                c.grams(),
                                                c.confidence(),
                                                c.modelFoodCode()))
                        .toList(),
                pair.items().stream()
                        .map(
                                i ->
                                        new Item(
                                                i.foodName(),
                                                i.foodId(),
                                                i.personalFood(),
                                                i.grams(),
                                                i.candidateRegionNo(),
                                                i.candidateRank()))
                        .toList(),
                pair.corrected(),
                seoul(pair.eatenAt()),
                pair.mealType(),
                pair.deleted(),
                pair.photoUrl());
    }

    static OffsetDateTime seoul(LocalDateTime time) {
        return time.atZone(SEOUL).toOffsetDateTime();
    }
}
