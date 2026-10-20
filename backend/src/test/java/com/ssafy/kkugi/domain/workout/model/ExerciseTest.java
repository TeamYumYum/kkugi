package com.ssafy.kkugi.domain.workout.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

// 운동의 규칙(docs/design/models/workout.md 1.1): 이름·부위·장비가 하나라도 비면 만들 수 없다.
class ExerciseTest {

    @Test
    void 이름_부위_장비가_있으면_만들어진다() {
        Exercise exercise =
                new Exercise(
                        "0042",
                        "바벨 벤치프레스",
                        "Bench Press: Barbell",
                        BodyPart.CHEST,
                        Equipment.BARBELL,
                        true,
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL));

        assertThat(exercise.getSourceId()).isEqualTo("0042");
        assertThat(exercise.getNameKo()).isEqualTo("바벨 벤치프레스");
        assertThat(exercise.getNameEn()).isEqualTo("Bench Press: Barbell");
        assertThat(exercise.getBodyPart()).isEqualTo(BodyPart.CHEST);
        assertThat(exercise.getEquipment()).isEqualTo(Equipment.BARBELL);
        assertThat(exercise.isActive()).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void 한국어_이름이_비면_만들어지지_않는다(String nameKo) {
        assertInvalid(
                () ->
                        new Exercise(
                                "0042",
                                nameKo,
                                "Bench Press: Barbell",
                                BodyPart.CHEST,
                                Equipment.BARBELL,
                                true,
                                new ExerciseRecordingPolicy(
                                        ExerciseRecordType.WEIGHT_REPS,
                                        ExerciseWeightType.EXTERNAL)));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void 영어_이름이_비면_만들어지지_않는다(String nameEn) {
        assertInvalid(
                () ->
                        new Exercise(
                                "0042",
                                "바벨 벤치프레스",
                                nameEn,
                                BodyPart.CHEST,
                                Equipment.BARBELL,
                                true,
                                new ExerciseRecordingPolicy(
                                        ExerciseRecordType.WEIGHT_REPS,
                                        ExerciseWeightType.EXTERNAL)));
    }

    @Test
    void 부위나_장비가_없으면_만들어지지_않는다() {
        assertInvalid(
                () ->
                        new Exercise(
                                "0042",
                                "바벨 벤치프레스",
                                "Bench Press: Barbell",
                                null,
                                Equipment.BARBELL,
                                true,
                                new ExerciseRecordingPolicy(
                                        ExerciseRecordType.WEIGHT_REPS,
                                        ExerciseWeightType.EXTERNAL)));
        assertInvalid(
                () ->
                        new Exercise(
                                "0042",
                                "바벨 벤치프레스",
                                "Bench Press: Barbell",
                                BodyPart.CHEST,
                                null,
                                true,
                                new ExerciseRecordingPolicy(
                                        ExerciseRecordType.WEIGHT_REPS,
                                        ExerciseWeightType.EXTERNAL)));
    }

    @Test
    void 종목_기록_기준이_없으면_만들어지지_않는다() {
        assertInvalid(
                () ->
                        new Exercise(
                                "0042",
                                "바벨 벤치프레스",
                                "Bench Press: Barbell",
                                BodyPart.CHEST,
                                Equipment.BARBELL,
                                true,
                                null));
    }

    private static void assertInvalid(Runnable creation) {
        assertThatThrownBy(creation::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }
}
