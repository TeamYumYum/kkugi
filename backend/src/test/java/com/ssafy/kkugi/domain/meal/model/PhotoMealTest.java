package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.MealItemTest.rice;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDateTime;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 플랜 S15P31E101-175 T2~T4, S15P31E101-660 T9·T10. 사진 식사의 사진 연결과 (영역, 후보 순번) 규칙(모델 1.1).
class PhotoMealTest {

    private static final String CLIENT_UUID = "3f2b8c1e-9d4a-4f6b-8e2c-1a7d5b9c0e34";
    private static final long MEMBER_ID = 1L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 13, 0);
    private static final LocalDateTime EATEN_AT = LocalDateTime.of(2026, 10, 20, 12, 30);
    // 영역 둘, 영역마다 후보 하나
    private static final MealPhotoReference TWO_CANDIDATES =
            new MealPhotoReference(42L, MEMBER_ID, List.of(1, 1));
    // 사진 전체 영역 하나에 대안 후보 셋
    private static final MealPhotoReference ALTERNATIVES =
            new MealPhotoReference(44L, MEMBER_ID, List.of(3));
    private static final MealPhotoReference FAILED =
            new MealPhotoReference(43L, MEMBER_ID, List.of());

    @Test
    void 사진_식사는_사진_인식과_후보_수를_남긴다() {
        Meal meal =
                photoMeal(
                        TWO_CANDIDATES,
                        List.of(rice(250).fromCandidate(1, 1), MealItem.unlisted("김밥")));

        assertThat(meal.hasPhoto()).isTrue();
        assertThat(meal.getPhotoRecognitionId()).isEqualTo(42L);
        assertThat(meal.getPhotoCandidateCount()).isEqualTo(2);
        assertThat(meal.getItems()).extracting(MealItem::getCandidateRank).containsExactly(1, null);
        assertThat(meal.getItems())
                .extracting(MealItem::getCandidateRegionNo)
                .containsExactly(1, null);
    }

    @Test
    void 한_영역의_대안_가운데_하나를_고른다() {
        Meal meal = photoMeal(ALTERNATIVES, List.of(rice(210).fromCandidate(1, 2)));

        assertThat(meal.getPhotoCandidateCount()).isEqualTo(3);
        assertThat(meal.getItems())
                .extracting(MealItem::getCandidateRegionNo, MealItem::getCandidateRank)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(1, 2));
    }

    // S15P31E101-660 T9·T10
    @ParameterizedTest
    @ValueSource(strings = {"sameRegion", "rank4", "region2"})
    void 한_영역에서는_후보_하나만_고르고_없는_후보는_거절한다(String input) {
        List<MealItem> items =
                switch (input) {
                    case "sameRegion" ->
                            List.of(
                                    rice(210).fromCandidate(1, 1),
                                    MealItem.unlisted("김밥").fromCandidate(1, 2));
                    case "rank4" -> List.of(rice(210).fromCandidate(1, 4));
                    case "region2" -> List.of(rice(210).fromCandidate(2, 1));
                    default -> throw new IllegalArgumentException(input);
                };

        assertThatThrownBy(() -> photoMeal(ALTERNATIVES, items))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    void 인식에_실패한_사진도_식사에_붙는다() {
        Meal meal = photoMeal(FAILED, List.of(rice(210)));

        assertThat(meal.getPhotoRecognitionId()).isEqualTo(43L);
        assertThat(meal.getPhotoCandidateCount()).isZero();
    }

    // T2
    @ParameterizedTest
    @ValueSource(strings = {"rank3", "rank0", "duplicate", "noPhoto", "failedPhoto"})
    void 사진_식사의_후보_순번을_확인한다(String input) {
        ThrowingCallable record =
                switch (input) {
                    case "rank3" ->
                            () -> photoMeal(TWO_CANDIDATES, List.of(rice(210).fromCandidate(3, 1)));
                    case "rank0" ->
                            () -> photoMeal(TWO_CANDIDATES, List.of(rice(210).fromCandidate(0, 1)));
                    case "duplicate" ->
                            () ->
                                    photoMeal(
                                            TWO_CANDIDATES,
                                            List.of(
                                                    rice(210).fromCandidate(1, 1),
                                                    MealItem.unlisted("김밥").fromCandidate(1, 1)));
                    case "noPhoto" -> () -> photoMeal(null, List.of(rice(210).fromCandidate(1, 1)));
                    case "failedPhoto" ->
                            () -> photoMeal(FAILED, List.of(rice(210).fromCandidate(1, 1)));
                    default -> throw new IllegalArgumentException(input);
                };

        assertThatThrownBy(record)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    void 다른_회원의_사진_인식은_붙이지_못한다() {
        assertThatThrownBy(
                        () ->
                                photoMeal(
                                        new MealPhotoReference(42L, 2L, List.of(2)),
                                        List.of(rice(210))))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    // T3
    @ParameterizedTest
    @ValueSource(strings = {"otherPhoto", "withoutPhoto", "photoOnPlainMeal"})
    void 사진_연결은_바뀌지_않고_다른_사진이면_거절한다(String input) {
        Meal meal =
                input.equals("photoOnPlainMeal")
                        ? photoMeal(null, List.of(rice(210)))
                        : photoMeal(TWO_CANDIDATES, List.of(rice(210).fromCandidate(1, 1)));
        MealPhotoReference requested =
                switch (input) {
                    case "otherPhoto" -> new MealPhotoReference(99L, MEMBER_ID, List.of(1));
                    case "withoutPhoto" -> null;
                    default -> TWO_CANDIDATES;
                };
        List<MealItem> before = meal.getItems();

        for (int revision : new int[] {1, 2}) {
            assertThatThrownBy(
                            () ->
                                    meal.resubmit(
                                            MEMBER_ID,
                                            revision,
                                            EATEN_AT,
                                            MealType.DINNER,
                                            List.of(MealItem.unlisted("라면")),
                                            requested,
                                            NOW))
                    .isInstanceOf(MealException.PhotoRecognitionConflict.class);
        }
        assertThat(meal.getItems()).isEqualTo(before);
        assertThat(meal.getClientRevision()).isEqualTo(1);
    }

    @Test
    void 같은_사진으로_다시_오면_순번대로_처리한다() {
        Meal meal = photoMeal(TWO_CANDIDATES, List.of(rice(210).fromCandidate(1, 1)));

        meal.resubmit(
                MEMBER_ID,
                2,
                EATEN_AT,
                MealType.LUNCH,
                List.of(
                        rice(300).fromCandidate(1, 1),
                        MealItem.unlisted("돼지고기김치찌개").fromCandidate(2, 1)),
                TWO_CANDIDATES,
                NOW);

        assertThat(meal.getClientRevision()).isEqualTo(2);
        assertThat(meal.getItems())
                .extracting(MealItem::getCandidateRegionNo)
                .containsExactly(1, 2);
    }

    @Test
    void 같은_순번이면_후보_순번까지_같아야_같은_내용이다() {
        Meal meal = photoMeal(TWO_CANDIDATES, List.of(rice(210).fromCandidate(1, 1)));

        assertThatThrownBy(
                        () ->
                                meal.resubmit(
                                        MEMBER_ID,
                                        1,
                                        EATEN_AT,
                                        MealType.LUNCH,
                                        List.of(rice(210)),
                                        TWO_CANDIDATES,
                                        NOW))
                .isInstanceOf(MealException.ClientRevisionConflict.class);
    }

    // T4
    @Test
    void 사진_식사를_고쳐도_사진과_후보_수가_남는다() {
        Meal meal = photoMeal(TWO_CANDIDATES, List.of(rice(210).fromCandidate(1, 1)));

        meal.change(
                EATEN_AT,
                MealType.LUNCH,
                List.of(MealItem.unlisted("김치찌개").fromCandidate(2, 1), MealItem.unlisted("김밥")),
                TWO_CANDIDATES,
                NOW);

        assertThat(meal.getPhotoRecognitionId()).isEqualTo(42L);
        assertThat(meal.getPhotoCandidateCount()).isEqualTo(2);
        assertThat(meal.getItems())
                .extracting(MealItem::getCandidateRegionNo)
                .containsExactly(2, null);
        assertThatThrownBy(
                        () ->
                                meal.change(
                                        EATEN_AT,
                                        MealType.LUNCH,
                                        List.of(rice(210).fromCandidate(3, 1)),
                                        TWO_CANDIDATES,
                                        NOW))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
        assertThat(meal.getItems())
                .extracting(MealItem::getCandidateRegionNo)
                .containsExactly(2, null);
    }

    private static Meal photoMeal(MealPhotoReference photo, List<MealItem> items) {
        return Meal.record(CLIENT_UUID, MEMBER_ID, 1, EATEN_AT, MealType.LUNCH, items, photo, NOW);
    }
}
