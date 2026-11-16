package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.FoodRepositoryTest.food;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

// 플랜 T5·T6. 사진 인식과 사진의 저장, 회원별 조회 제한(REQ-NF-02), 후보 매핑용 음식 조회.
@SpringBootTest
@Transactional
class MealPhotoRecognitionRepositoryTest {

    @Autowired private MealPhotoRecognitionRepository repository;
    @Autowired private FoodRepository foodRepository;
    @Autowired private EntityManager entityManager;

    @Test
    void 같은_회원은_후보와_사진_키를_함께_읽고_바이트는_싣지_않는다() {
        Food rice = foodRepository.save(food("쌀밥", true));
        MealPhotoRecognition saved =
                repository.save(
                        PhotoFixtures.separateFoods(
                                10L,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                PhotoFixtures.model(),
                                List.of(
                                        RecognitionCandidate.listed(
                                                1, "01", new BigDecimal("0.7"), rice),
                                        PhotoFixtures.unlisted(2, "김치"))));
        clear();

        MealPhotoRecognition found =
                repository.findByIdAndMemberId(saved.getId(), 10L).orElseThrow();

        assertThat(found.getStatus()).isEqualTo(RecognitionStatus.RECOGNIZED);
        assertThat(found.getModel()).isEqualTo(PhotoFixtures.model());
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getCandidates())
                .extracting(
                        RecognitionCandidate::getRegionNo,
                        RecognitionCandidate::getRank,
                        RecognitionCandidate::getFoodName)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, 1, "쌀밥"),
                        org.assertj.core.groups.Tuple.tuple(2, 1, "김치"));
        assertThat(found.getCandidates().get(0).getFoodId()).isEqualTo(rice.getId());
        assertThat(found.getCandidates().get(0).getAmount()).isEqualTo(new FoodAmount(230));
        assertThat(found.getCandidates().get(0).getConfidence()).isEqualByComparingTo("0.7");
        assertThat(found.getCandidates().get(1).getFoodId()).isNull();
        // 사진 주소를 만들려고 사진(객체 키)을 함께 읽는다. 바이트는 DB에 없다(S15P31E101-387)
        assertThat(Hibernate.isInitialized(found.getPhoto())).isTrue();
        assertThat(found.getPhoto().getObjectKey()).isEqualTo(saved.getPhoto().getObjectKey());
        assertThat(found.getPhoto().getContent()).isNull();
    }

    @Test
    void 다른_회원의_사진_인식과_사진은_읽히지_않는다() {
        MealPhotoRecognition saved = saveFailed(10L, PhotoFixtures.png());
        clear();

        assertThat(repository.findByIdAndMemberId(saved.getId(), 11L)).isEmpty();
        assertThat(repository.findByIdAndMemberId(saved.getId() + 1000, 10L)).isEmpty();
    }

    @Test
    void 실패한_인식도_사진과_이유가_남는다() {
        byte[] content = PhotoFixtures.webp();
        MealPhotoRecognition saved = saveFailed(10L, content);
        clear();

        MealPhotoRecognition found =
                repository.findByIdAndMemberId(saved.getId(), 10L).orElseThrow();
        assertThat(found.getStatus()).isEqualTo(RecognitionStatus.FAILED);
        assertThat(found.getFailureReason()).isEqualTo(RecognitionFailure.UNAVAILABLE);
        assertThat(found.getModel()).isNull();
        assertThat(found.getCandidates()).isEmpty();

        // 바이트는 저장소에 두고 DB에는 객체 키만 남는다(S15P31E101-387)
        MealPhoto photo = found.getPhoto();
        assertThat(photo.getObjectKey()).isEqualTo(saved.getPhoto().getObjectKey()).isNotNull();
        assertThat(photo.getContent()).isNull();
        assertThat(photo.getFormat()).isEqualTo(PhotoFormat.WEBP);
        assertThat(photo.getSizeBytes()).isEqualTo(content.length);
    }

    @Test
    void 이름이_정확히_같은_제공_중인_음식만_찾는다() {
        foodRepository.save(food("쌀밥", true));
        foodRepository.save(food("김치", false));
        foodRepository.save(food("김치찌개", true));
        entityManager.flush();

        assertThat(foodRepository.findByActiveTrueAndNameIn(List.of("쌀밥", "김치", "찌개", "쌀")))
                .extracting(Food::getName)
                .containsExactly("쌀밥");
    }

    // S15P31E101-719 T6. 요청 식별 값은 유일하고, 값이 없는 사진 인식은 여럿 남는다
    @Test
    void 같은_요청_식별_값은_두_번_저장되지_않고_값_없는_행은_여럿이다() {
        UUID clientUuid = UUID.randomUUID();
        repository.save(failed(10L, PhotoFixtures.png()).requestedAs(clientUuid));
        saveFailed(10L, PhotoFixtures.png());
        saveFailed(10L, PhotoFixtures.png());
        clear();

        assertThat(repository.findByClientUuid(clientUuid.toString()))
                .get()
                .extracting(MealPhotoRecognition::getClientUuid)
                .isEqualTo(clientUuid.toString());
        assertThatThrownBy(
                        () ->
                                repository.save(
                                        failed(11L, PhotoFixtures.jpeg()).requestedAs(clientUuid)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static MealPhotoRecognition failed(long memberId, byte[] content) {
        return MealPhotoRecognition.failed(
                memberId, MealPhoto.of(content), RecognitionFailure.UNAVAILABLE);
    }

    private MealPhotoRecognition saveFailed(long memberId, byte[] content) {
        return repository.save(
                MealPhotoRecognition.failed(
                        memberId, MealPhoto.of(content), RecognitionFailure.UNAVAILABLE));
    }

    private void clear() {
        entityManager.flush();
        entityManager.clear();
    }
}
