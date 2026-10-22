package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.PhotoFixtures.model;
import static com.ssafy.kkugi.domain.meal.model.PhotoFixtures.unlisted;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

// 플랜 T4. 사진 인식의 후보 수와 순위, 실패 결과(모델 1.1, 2.2 사진 인식).
class MealPhotoRecognitionTest {

    private static final MealPhoto PHOTO = MealPhoto.of(PhotoFixtures.jpeg());

    @Test
    void 성공_결과는_모델과_후보를_가진다() {
        RecognitionCandidate rice =
                RecognitionCandidate.listed(1, "01", new BigDecimal("0.8"), PhotoFixtures.rice(7L));
        List<RecognitionCandidate> candidates =
                List.of(rice, unlisted(2, "김치"), unlisted(3, "계란말이"));

        MealPhotoRecognition recognition =
                MealPhotoRecognition.recognized(10L, PHOTO, model(), candidates);

        assertThat(recognition.getMemberId()).isEqualTo(10L);
        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.RECOGNIZED);
        assertThat(recognition.isRecognized()).isTrue();
        assertThat(recognition.getFailureReason()).isNull();
        assertThat(recognition.getModel()).isEqualTo(model());
        assertThat(recognition.getCandidates()).containsExactlyElementsOf(candidates);
        assertThat(recognition.getPhoto()).isSameAs(PHOTO);
    }

    @Test
    void 후보가_하나여도_성공이다() {
        MealPhotoRecognition recognition =
                MealPhotoRecognition.recognized(10L, PHOTO, model(), List.of(unlisted(1, "김밥")));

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
    void 같은_음식이_두_번_나오면_계약_위반이다() {
        assertInvalid(List.of(unlisted(1, "김밥"), unlisted(2, "김밥")));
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
        assertThatThrownBy(() -> MealPhotoRecognition.recognized(10L, PHOTO, model(), candidates))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
