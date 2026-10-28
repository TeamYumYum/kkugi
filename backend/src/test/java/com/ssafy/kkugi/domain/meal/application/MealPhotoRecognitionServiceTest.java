package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Failed;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Recognized;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.RecognizedFood;
import com.ssafy.kkugi.domain.meal.model.ExifFixtures;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.domain.meal.model.PhotoGpsRemover;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.domain.meal.model.RecognitionModel;
import com.ssafy.kkugi.domain.meal.model.RecognitionStatus;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

// 플랜 T7·T8. 인식 이름의 음식 목록 매핑, 실패 보관, 계약 위반 응답, 회원별 조회 제한(모델 1.1, REQ-NF-02).
// 인식 서버는 대역이다. 실제 호출은 VisionFoodPhotoRecognizerTest가 확인한다.
@SpringBootTest
@Transactional
class MealPhotoRecognitionServiceTest {

    private static final long MEMBER = 10L;
    private static final RecognitionModel MODEL =
            new RecognitionModel("nyamnyam-vision", "3", "Production");

    @Autowired private MealPhotoRecognitionService service;
    @Autowired private FoodRepository foodRepository;
    @Autowired private MealPhotoRecognitionRepository recognitionRepository;
    @Autowired private EntityManager entityManager;
    @MockitoBean private FoodPhotoRecognizer recognizer;

    @Test
    void 일반_음식_인식은_ID가_작은_브랜드보다_대표_음식을_우선한다() {
        NutritionPer100g nutrition = NutritionPer100g.ZERO;
        Food brand =
                foodRepository.save(new Food("BRAND-FIRST", "테스트음식", nutrition, null, true, "업체A"));
        Food general =
                foodRepository.save(new Food("GENERAL-SECOND", "테스트음식", nutrition, null, true));
        assertThat(brand.getId()).isLessThan(general.getId());
        recognizes(food(1, "테스트음식"));
        MealPhotoRecognition recognition = service.recognize(MEMBER, PhotoFixtures.jpeg());
        assertThat(recognition.getCandidates().getFirst().getFoodId()).isEqualTo(general.getId());
        assertThat(recognition.getCandidates().getFirst().getAmount())
                .isEqualTo(new FoodAmount(100));
    }

    @Test
    void 인식_이름과_같은_음식은_목록의_기준_중량과_영양으로_후보가_된다() {
        Food rice = foodRepository.save(food("쌀밥", 210, true));
        recognizes(food(1, "쌀밥"), food(2, "돼지고기김치찌개"));

        MealPhotoRecognition recognition = service.recognize(MEMBER, PhotoFixtures.jpeg());

        assertThat(recognition.getId()).isNotNull();
        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.RECOGNIZED);
        assertThat(recognition.getModel()).isEqualTo(MODEL);
        List<RecognitionCandidate> candidates = recognition.getCandidates();
        assertThat(candidates)
                .extracting(
                        RecognitionCandidate::getRank,
                        RecognitionCandidate::getFoodId,
                        RecognitionCandidate::getFoodName,
                        RecognitionCandidate::getAmount)
                .containsExactly(
                        tuple(1, rice.getId(), "쌀밥", new FoodAmount(210)),
                        tuple(2, null, "돼지고기김치찌개", FoodAmount.ZERO));
        assertThat(candidates.get(0).nutrition().kcal()).isEqualByComparingTo("273");
        assertThat(candidates.get(1).getNutritionPer100g()).isEqualTo(NutritionPer100g.ZERO);
        then(recognizer).should().recognize(PhotoFixtures.jpeg(), PhotoFormat.JPEG);
    }

    @Test
    void 제공을_멈춘_음식과_글자가_다른_이름은_목록에_없는_음식이다() {
        foodRepository.save(food("김치", 50, false));
        foodRepository.save(food("김치찌개", 300, true));
        recognizes(food(1, "김치"), food(2, "김치 찌개"));

        MealPhotoRecognition recognition = service.recognize(MEMBER, PhotoFixtures.png());

        assertThat(recognition.getCandidates())
                .allSatisfy(candidate -> assertThat(candidate.isListed()).isFalse());
    }

    // S15P31E101-328 T5
    @Test
    void 인식_서버와_저장소는_GPS를_지운_사진을_받는다() {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        byte[] source = ExifFixtures.jpegWithGps();
        byte[] withoutGps = PhotoGpsRemover.remove(source, PhotoFormat.JPEG);
        assertThat(ExifFixtures.hasGpsValue(withoutGps)).isFalse();

        MealPhotoRecognition recognition = service.recognize(MEMBER, source);
        flushAndClear();

        then(recognizer).should().recognize(withoutGps, PhotoFormat.JPEG);
        assertThat(service.photo(MEMBER, recognition.getId()).getContent()).isEqualTo(withoutGps);
    }

    @Test
    void 인식에_실패해도_사진과_이유가_남는다() {
        given(recognizer.recognize(any(), any()))
                .willReturn(new Failed(RecognitionFailure.TIMEOUT));

        MealPhotoRecognition recognition = service.recognize(MEMBER, PhotoFixtures.webp());
        flushAndClear();

        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.FAILED);
        assertThat(recognition.getFailureReason()).isEqualTo(RecognitionFailure.TIMEOUT);
        assertThat(recognition.getCandidates()).isEmpty();
        assertThat(service.photo(MEMBER, recognition.getId()).getContent())
                .isEqualTo(PhotoFixtures.webp());
    }

    @Test
    void 계약에_맞지_않는_인식_결과는_사진을_남기고_INVALID_RESPONSE_실패다() {
        recognizes(food(1, "김밥"), food(2, "김밥"));

        MealPhotoRecognition recognition = service.recognize(MEMBER, PhotoFixtures.jpeg());

        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.FAILED);
        assertThat(recognition.getFailureReason()).isEqualTo(RecognitionFailure.INVALID_RESPONSE);
        assertThat(recognition.getId()).isNotNull();
    }

    @Test
    void 신뢰도가_순위와_반대로_온_인식_결과도_INVALID_RESPONSE_실패다() {
        recognizes(
                new RecognizedFood(1, "01", "김밥", new BigDecimal("0.1")),
                new RecognizedFood(2, "02", "라면", new BigDecimal("0.9")));

        MealPhotoRecognition recognition = service.recognize(MEMBER, PhotoFixtures.jpeg());

        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.FAILED);
        assertThat(recognition.getFailureReason()).isEqualTo(RecognitionFailure.INVALID_RESPONSE);
        assertThat(recognition.getCandidates()).isEmpty();
        assertThat(service.photo(MEMBER, recognition.getId()).getContent())
                .isEqualTo(PhotoFixtures.jpeg());
    }

    @Test
    void 받을_수_없는_사진이면_인식_서버를_부르지_않는다() {
        assertError(() -> service.recognize(MEMBER, new byte[0]), ErrorCode.INVALID_INPUT);
        assertError(
                () -> service.recognize(MEMBER, PhotoFixtures.gif()),
                ErrorCode.UNSUPPORTED_MEDIA_TYPE);
        assertError(
                () -> service.recognize(MEMBER, PhotoFixtures.jpeg(10 * 1024 * 1024 + 1)),
                ErrorCode.CONTENT_TOO_LARGE);

        then(recognizer).should(never()).recognize(any(), any());
    }

    @Test
    void 다른_회원의_사진_인식과_사진은_찾을_수_없다() {
        given(recognizer.recognize(any(), any()))
                .willReturn(new Failed(RecognitionFailure.UNAVAILABLE));
        long id = service.recognize(MEMBER, PhotoFixtures.jpeg()).getId();
        flushAndClear();

        assertThat(service.get(MEMBER, id).getId()).isEqualTo(id);
        assertError(() -> service.get(MEMBER + 1, id), ErrorCode.NOT_FOUND);
        assertError(() -> service.photo(MEMBER + 1, id), ErrorCode.NOT_FOUND);
        assertError(() -> service.get(MEMBER, id + 1000), ErrorCode.NOT_FOUND);
    }

    // 플랜 S15P31E101-283 T18. 탈퇴로 회원 ID가 지워진 사진 인식은 누구도 회원 조회로 읽지 못한다
    @Test
    void 회원_ID가_없는_사진_인식은_조회와_사진_조회가_되지_않는다() {
        given(recognizer.recognize(any(), any()))
                .willReturn(new Failed(RecognitionFailure.UNAVAILABLE));
        long id = service.recognize(MEMBER, PhotoFixtures.jpeg()).getId();
        flushAndClear();

        recognitionRepository.clearMemberId(MEMBER);

        assertError(() -> service.get(MEMBER, id), ErrorCode.NOT_FOUND);
        assertError(() -> service.photo(MEMBER, id), ErrorCode.NOT_FOUND);
    }

    // 플랜 D12. 인식을 기다리는 동안 트랜잭션(DB 연결)을 잡지 않는다. 테스트 트랜잭션을 끄고 확인한다
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 인식_서버는_트랜잭션_밖에서_부른다() {
        AtomicBoolean inTransaction = new AtomicBoolean(true);
        given(recognizer.recognize(any(), any()))
                .willAnswer(
                        invocation -> {
                            inTransaction.set(
                                    TransactionSynchronizationManager.isActualTransactionActive());
                            return new Failed(RecognitionFailure.ERROR);
                        });

        service.recognize(MEMBER, PhotoFixtures.jpeg());

        assertThat(inTransaction).isFalse();
    }

    private void recognizes(RecognizedFood... foods) {
        given(recognizer.recognize(any(), any()))
                .willReturn(
                        new Recognized(
                                MODEL.name(), MODEL.version(), MODEL.stage(), List.of(foods)));
    }

    private static RecognizedFood food(int rank, String name) {
        return new RecognizedFood(rank, "0" + rank, name, new BigDecimal("0.4"));
    }

    private static Food food(String name, int servingGrams, boolean active) {
        return new Food(
                "S-" + name,
                name,
                new NutritionPer100g(
                        new BigDecimal("130"),
                        new BigDecimal("28.1"),
                        new BigDecimal("2.5"),
                        new BigDecimal("0.3")),
                servingGrams,
                active);
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private static void assertError(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
