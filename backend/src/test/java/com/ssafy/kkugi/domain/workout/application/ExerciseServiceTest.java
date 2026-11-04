package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordingPolicy;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

// 운동 목록 검색 규칙(docs/design/models/workout.md 1.1 조회 규칙). H2에 운동을 직접 넣는다(테스트에서는 Flyway가 꺼져 있다).
@SpringBootTest
@Transactional
class ExerciseServiceTest {

    @Autowired private EntityManager entityManager;

    @Autowired private ExerciseService exerciseService;
    @Autowired private ExerciseRepository exerciseRepository;

    @Test
    void 한국어_이름_일부로_찾는다() {
        save("0042", "바벨 벤치프레스", "Bench Press: Barbell", BodyPart.CHEST, Equipment.BARBELL);
        save("0101", "바벨 스쿼트", "Squat: Barbell", BodyPart.LOWER_BODY, Equipment.BARBELL);

        assertThat(namesOf(search("벤치", null))).containsExactly("바벨 벤치프레스");
    }

    @Test
    void 영어_이름_일부로_대소문자_없이_찾는다() {
        save("0042", "바벨 벤치프레스", "Bench Press: Barbell", BodyPart.CHEST, Equipment.BARBELL);
        save("0101", "바벨 스쿼트", "Squat: Barbell", BodyPart.LOWER_BODY, Equipment.BARBELL);

        assertThat(namesOf(search("bench", null))).containsExactly("바벨 벤치프레스");
        assertThat(namesOf(search("BENCH", null))).containsExactly("바벨 벤치프레스");
    }

    @Test
    void 부위와_검색어를_함께_주면_둘_다_맞는_운동만() {
        saveChestAndShoulder();

        assertThat(namesOf(search("프레스", BodyPart.CHEST))).containsExactly("바벨 벤치프레스");
    }

    @Test
    void 부위만_주면_그_부위_운동만() {
        saveChestAndShoulder();

        assertThat(namesOf(search(null, BodyPart.CHEST)))
                .containsExactlyInAnyOrder("바벨 벤치프레스", "덤벨 플라이");
    }

    @Test
    void 유산소_부위로_찾으면_유산소_운동만() {
        save("9001", "러닝머신", "Treadmill", BodyPart.CARDIO, Equipment.MACHINE);
        save("0042", "바벨 벤치프레스", "Bench Press: Barbell", BodyPart.CHEST, Equipment.BARBELL);

        assertThat(namesOf(search(null, BodyPart.CARDIO))).containsExactly("러닝머신");
    }

    @Test
    void 제공을_멈춘_운동은_나오지_않는다() {
        save("0042", "바벨 벤치프레스", "Bench Press: Barbell", BodyPart.CHEST, Equipment.BARBELL);
        exerciseRepository.save(
                new Exercise(
                        "0047",
                        "덤벨 벤치프레스",
                        "Bench Press: Dumbbell",
                        BodyPart.CHEST,
                        Equipment.DUMBBELL,
                        false,
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL)));

        assertThat(namesOf(search(null, null))).containsExactly("바벨 벤치프레스");
    }

    @Test
    void 한국어_이름_가나다순이다() {
        save(
                "0043",
                "인클라인 바벨 벤치프레스",
                "Incline Bench Press: Barbell",
                BodyPart.CHEST,
                Equipment.BARBELL);
        save("0042", "바벨 벤치프레스", "Bench Press: Barbell", BodyPart.CHEST, Equipment.BARBELL);

        assertThat(namesOf(search(null, null))).containsExactly("바벨 벤치프레스", "인클라인 바벨 벤치프레스");
    }

    @Test
    void 빈_검색어는_조건이_없다() {
        saveChestAndShoulder();

        assertThat(search("  ", null)).hasSize(3);
    }

    @Test
    void 퍼센트와_밑줄은_글자로_찾는다() {
        saveChestAndShoulder();

        assertThat(search("%", null)).isEmpty();
        assertThat(search("_", null)).isEmpty();
    }

    @Test
    void 기록_기준이_저장과_재조회_뒤에도_보존된다() {
        List<ExerciseRecordingPolicy> policies =
                List.of(
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL),
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.ADDITIONAL),
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.ASSISTANCE),
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.REPS, ExerciseWeightType.NONE),
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.DURATION, ExerciseWeightType.NONE));
        for (int i = 0; i < policies.size(); i++) {
            Exercise saved =
                    exerciseRepository.saveAndFlush(
                            new Exercise(
                                    "policy" + i,
                                    "정책" + i,
                                    "Policy" + i,
                                    BodyPart.CORE,
                                    Equipment.BODYWEIGHT,
                                    true,
                                    policies.get(i)));
            Long id = saved.getId();
            entityManager.clear();
            assertThat(exerciseRepository.findById(id).orElseThrow().getRecordingPolicy())
                    .isEqualTo(policies.get(i));
        }
        assertThat(search(null, null)).hasSize(5);
    }

    private void saveChestAndShoulder() {
        save("0042", "바벨 벤치프레스", "Bench Press: Barbell", BodyPart.CHEST, Equipment.BARBELL);
        save(
                "0003",
                "덤벨 숄더 프레스",
                "Shoulder Press: Dumbbell",
                BodyPart.SHOULDER,
                Equipment.DUMBBELL);
        save("0050", "덤벨 플라이", "Fly: Dumbbell", BodyPart.CHEST, Equipment.DUMBBELL);
    }

    private void save(
            String sourceId, String nameKo, String nameEn, BodyPart bodyPart, Equipment equipment) {
        exerciseRepository.save(
                new Exercise(
                        sourceId,
                        nameKo,
                        nameEn,
                        bodyPart,
                        equipment,
                        true,
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL)));
    }

    private List<Exercise> search(String keyword, BodyPart bodyPart) {
        return exerciseService.search(keyword, bodyPart, 0, 20).getContent();
    }

    private static List<String> namesOf(List<Exercise> exercises) {
        return exercises.stream().map(Exercise::getNameKo).toList();
    }
}
