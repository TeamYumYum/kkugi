package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.PhotoFixtures.model;
import static com.ssafy.kkugi.domain.meal.model.PhotoFixtures.unlisted;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

// 플랜 T4, S15P31E101-660 T3. 사진 인식의 영역과 영역별 후보 수·순위, 실패 결과(모델 1.1, 2.2 사진 인식).
class MealPhotoRecognitionTest {

    private static final MealPhoto PHOTO = MealPhoto.of(PhotoFixtures.jpeg());

    @Test
    void 성공_결과는_모델과_영역별_후보를_가진다() {
        RecognitionCandidate rice =
                RecognitionCandidate.listed(1, "01", new BigDecimal("0.8"), PhotoFixtures.rice(7L));
        List<RecognitionCandidate> candidates =
                List.of(rice, unlisted(2, "김치"), unlisted(3, "계란말이"));

        MealPhotoRecognition recognition =
                MealPhotoRecognition.recognized(
                        10L, PHOTO, model(), List.of(RecognitionRegion.wholePhoto(candidates)));

        assertThat(recognition.getMemberId()).isEqualTo(10L);
        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.RECOGNIZED);
        assertThat(recognition.isRecognized()).isTrue();
        assertThat(recognition.getFailureReason()).isNull();
        assertThat(recognition.getModel()).isEqualTo(model());
        assertThat(recognition.getCandidates()).containsExactlyElementsOf(candidates);
        assertThat(recognition.getRegions())
                .containsExactly(new RecognitionRegion(1, null, candidates));
        assertThat(recognition.getRegions().getFirst().top()).isEqualTo(rice);
        assertThat(recognition.getPhoto()).isSameAs(PHOTO);
    }

    @Test
    void 영역이_여럿이면_후보마다_영역_번호와_상자를_둔다() {
        RegionBox box =
                RegionBox.of(
                        new BigDecimal("0.1"),
                        new BigDecimal("0.2"),
                        new BigDecimal("0.3"),
                        new BigDecimal("0.4"));
        RecognitionRegion first =
                new RecognitionRegion(1, box, List.of(unlisted(1, "김밥"), unlisted(2, "김치")));
        RegionBox secondBox =
                RegionBox.of(
                        new BigDecimal("0.5"),
                        new BigDecimal("0.5"),
                        new BigDecimal("0.4"),
                        new BigDecimal("0.4"));
        RecognitionRegion second = new RecognitionRegion(2, secondBox, List.of(unlisted(1, "김밥")));

        MealPhotoRecognition recognition =
                MealPhotoRecognition.recognized(10L, PHOTO, model(), List.of(first, second));

        assertThat(recognition.getRegions())
                .extracting(RecognitionRegion::regionNo, RecognitionRegion::box)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, box),
                        org.assertj.core.groups.Tuple.tuple(2, secondBox));
        assertThat(recognition.getRegions().getFirst().candidates())
                .extracting(RecognitionCandidate::getFoodName)
                .containsExactly("김밥", "김치");
        assertThat(recognition.getCandidates())
                .extracting(RecognitionCandidate::getRegionNo, RecognitionCandidate::getBox)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, box),
                        org.assertj.core.groups.Tuple.tuple(1, box),
                        org.assertj.core.groups.Tuple.tuple(2, secondBox));
    }

    // S15P31E101-661 T23
    @Test
    void rejectsBoxlessRegionAmongMany() {
        RecognitionRegion boxed = new RecognitionRegion(1, box(), List.of(unlisted(1, "김밥")));
        RecognitionRegion boxless = new RecognitionRegion(2, null, List.of(unlisted(1, "김치")));

        assertInvalidRegions(List.of(boxed, boxless));
        assertInvalidRegions(List.of(boxless, boxed));
    }

    // S15P31E101-661 T24
    @Test
    void rejectsMoreThanSixRegions() {
        assertThat(MealPhotoRecognition.MAX_REGIONS).isEqualTo(6);
        assertThat(
                        MealPhotoRecognition.recognized(10L, PHOTO, model(), boxedRegions(6))
                                .getRegions())
                .hasSize(6);

        assertInvalidRegions(boxedRegions(7));
    }

    // S15P31E101-661 T24
    @Test
    void rejectsDifferentBoxInOneRegion() {
        RecognitionCandidate first = unlisted(1, "김밥").placedIn(1, box());
        RecognitionCandidate second =
                unlisted(2, "김치")
                        .placedIn(
                                1,
                                RegionBox.of(
                                        new BigDecimal("0.5"),
                                        new BigDecimal("0.5"),
                                        new BigDecimal("0.4"),
                                        new BigDecimal("0.4")));

        assertThatThrownBy(() -> RecognitionRegion.ofRows(1, List.of(first, second)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(
                        RecognitionRegion.ofRows(
                                        1, List.of(first, unlisted(2, "김치").placedIn(1, box())))
                                .box())
                .isEqualTo(box());
    }

    private static RegionBox box() {
        return RegionBox.of(
                new BigDecimal("0.1"),
                new BigDecimal("0.2"),
                new BigDecimal("0.3"),
                new BigDecimal("0.4"));
    }

    private static List<RecognitionRegion> boxedRegions(int count) {
        return java.util.stream.IntStream.rangeClosed(1, count)
                .mapToObj(no -> new RecognitionRegion(no, box(), List.of(unlisted(1, "음식" + no))))
                .toList();
    }

    @Test
    void 영역_번호는_1부터_빠짐없이_차례로_이어진다() {
        assertInvalidRegions(List.of());
        assertInvalidRegions(null);
        assertInvalidRegions(List.of(new RecognitionRegion(2, null, List.of(unlisted(1, "김밥")))));
        assertInvalidRegions(
                List.of(
                        new RecognitionRegion(1, null, List.of(unlisted(1, "김밥"))),
                        new RecognitionRegion(3, null, List.of(unlisted(1, "김치")))));
    }

    @Test
    void 영역_상자는_사진_안의_0과_1_사이_좌표다() {
        BigDecimal half = new BigDecimal("0.5");
        assertThatThrownBy(() -> RegionBox.of(new BigDecimal("-0.1"), half, half, half))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RegionBox.of(half, half, BigDecimal.ZERO, half))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RegionBox.of(new BigDecimal("0.6"), half, half, half))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(RegionBox.of(half, half, half, half).getWidth()).isEqualByComparingTo("0.5");
    }

    @Test
    void 후보가_하나여도_성공이다() {
        MealPhotoRecognition recognition =
                MealPhotoRecognition.recognized(
                        10L,
                        PHOTO,
                        model(),
                        List.of(RecognitionRegion.wholePhoto(List.of(unlisted(1, "김밥")))));

        assertThat(recognition.getCandidates()).hasSize(1);
    }

    @Test
    void 후보가_없거나_넷_이상이면_계약_위반이다() {
        assertInvalid(List.of());
        assertInvalid(null);
        // 순위 4는 후보를 만들 때 막히므로, 넷째 후보는 순위가 겹치는 모양으로만 만들 수 있다
        assertInvalid(
                List.of(unlisted(1, "a"), unlisted(2, "b"), unlisted(3, "c"), unlisted(3, "d")));
    }

    @Test
    void 순위는_1부터_빠짐없이_차례로_이어진다() {
        assertInvalid(List.of(unlisted(2, "김밥")));
        assertInvalid(List.of(unlisted(1, "김밥"), unlisted(3, "김치")));
        assertInvalid(List.of(unlisted(2, "김밥"), unlisted(1, "김치")));
    }

    @Test
    void 한_영역에_같은_음식이_두_번_나오면_계약_위반이다() {
        assertInvalid(List.of(unlisted(1, "김밥"), unlisted(2, "김밥")));
    }

    @Test
    void 신뢰도가_오르는_순서면_계약_위반이다() {
        assertInvalid(
                List.of(
                        RecognitionCandidate.unlisted(1, "01", new BigDecimal("0.2"), "김밥"),
                        RecognitionCandidate.unlisted(2, "02", new BigDecimal("0.7"), "김치")));
    }

    @Test
    void 실패_결과는_사진과_이유만_가진다() {
        MealPhotoRecognition recognition =
                MealPhotoRecognition.failed(10L, PHOTO, RecognitionFailure.TIMEOUT);

        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.FAILED);
        assertThat(recognition.isRecognized()).isFalse();
        assertThat(recognition.getFailureReason()).isEqualTo(RecognitionFailure.TIMEOUT);
        assertThat(recognition.getModel()).isNull();
        assertThat(recognition.getCandidates()).isEmpty();
        assertThat(recognition.getRegions()).isEmpty();
        assertThat(recognition.getPhoto()).isSameAs(PHOTO);
    }

    @Test
    void 모델_이름과_버전은_필수이고_빈_stage는_없는_것으로_본다() {
        assertThatThrownBy(() -> new RecognitionModel(" ", "1", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RecognitionModel("m", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RecognitionModel("m".repeat(101), "1", null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(new RecognitionModel("m", "1", " ").stage()).isNull();
        assertThat(new RecognitionModel("m", "1", null).stage()).isNull();
    }

    private static void assertInvalid(List<RecognitionCandidate> candidates) {
        assertInvalidRegions(
                candidates == null ? null : List.of(RecognitionRegion.wholePhoto(candidates)));
    }

    private static void assertInvalidRegions(List<RecognitionRegion> regions) {
        assertThatThrownBy(() -> MealPhotoRecognition.recognized(10L, PHOTO, model(), regions))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
