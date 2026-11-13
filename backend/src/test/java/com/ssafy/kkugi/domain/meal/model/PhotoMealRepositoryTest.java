package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.MealItemTest.rice;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

// 플랜 S15P31E101-175 T5. 사진 식사의 사진 인식 연결·후보 수·항목 순번 보관과 사진 인식 하나에 식사 하나 제약.
@SpringBootTest
@Transactional
class PhotoMealRepositoryTest {

    private static final long MEMBER_ID = 10L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 13, 0);

    @Autowired private MealRepository mealRepository;
    @Autowired private MealPhotoRecognitionRepository recognitionRepository;
    @Autowired private EntityManager entityManager;

    @Test
    void 사진_식사의_연결과_후보_순번이_남는다() {
        MealPhotoReference photo = MealPhotoReference.of(saveRecognition());
        Meal saved =
                mealRepository.saveAndFlush(
                        meal(
                                "3f2b8c1e-9d4a-4f6b-8e2c-1a7d5b9c0e34",
                                photo,
                                List.of(rice(250).fromCandidate(2, 1), MealItem.unlisted("김밥"))));
        entityManager.clear();

        Meal found = mealRepository.findByClientUuid(saved.getClientUuid()).orElseThrow();

        assertThat(found.getPhotoRecognitionId()).isEqualTo(photo.recognitionId());
        assertThat(found.getPhotoCandidateCount()).isEqualTo(2);
        assertThat(found.getItems())
                .extracting(MealItem::getCandidateRegionNo, MealItem::getCandidateRank)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(2, 1),
                        org.assertj.core.groups.Tuple.tuple(null, null));
        assertThat(mealRepository.existsByPhotoRecognitionId(photo.recognitionId())).isTrue();
        assertThat(mealRepository.existsByPhotoRecognitionId(photo.recognitionId() + 1)).isFalse();
    }

    @Test
    void 같은_사진_인식으로_두_번째_식사를_저장하지_못한다() {
        MealPhotoReference photo = MealPhotoReference.of(saveRecognition());
        mealRepository.saveAndFlush(
                meal("3f2b8c1e-9d4a-4f6b-8e2c-1a7d5b9c0e34", photo, List.of(rice(210))));

        assertThatThrownBy(
                        () ->
                                mealRepository.saveAndFlush(
                                        meal(
                                                "7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d",
                                                photo,
                                                List.of(rice(210)))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 여러_사진_인식을_회원_조건으로_한_번에_읽는다() {
        MealPhotoRecognition mine = saveRecognition();
        MealPhotoRecognition other =
                recognitionRepository.save(
                        MealPhotoRecognition.failed(
                                MEMBER_ID + 1,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                RecognitionFailure.TIMEOUT));
        entityManager.flush();
        entityManager.clear();

        List<MealPhotoRecognition> found =
                recognitionRepository.findByIdInAndMemberId(
                        List.of(mine.getId(), other.getId()), MEMBER_ID);

        assertThat(found).extracting(MealPhotoRecognition::getId).containsExactly(mine.getId());
        assertThat(found.get(0).getCandidates()).hasSize(2);
    }

    private MealPhotoRecognition saveRecognition() {
        MealPhotoRecognition recognition =
                recognitionRepository.save(
                        PhotoFixtures.separateFoods(
                                MEMBER_ID,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                PhotoFixtures.model(),
                                List.of(
                                        PhotoFixtures.unlisted(1, "쌀밥"),
                                        PhotoFixtures.unlisted(2, "김치찌개"))));
        entityManager.flush();
        return recognition;
    }

    private static Meal meal(String clientUuid, MealPhotoReference photo, List<MealItem> items) {
        return Meal.record(
                clientUuid,
                MEMBER_ID,
                1,
                LocalDateTime.of(2026, 10, 20, 12, 30),
                MealType.LUNCH,
                items,
                photo,
                NOW);
    }
}
