package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Failed;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Recognized;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.RecognizedFood;
import com.ssafy.kkugi.domain.meal.model.ExifFixtures;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhoto;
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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

// 플랜 T7·T8. 인식 이름의 음식 목록 매핑, 실패 보관, 계약 위반 응답, 회원별 조회 제한(모델 1.1, REQ-NF-02).
// 인식 서버와 사진 저장소는 대역이다. 실제 호출은 VisionFoodPhotoRecognizerTest와 S3MealPhotoStorageTest가 확인한다.
// S15P31E101-387 T6·T7. 사진은 저장소에 먼저 두고, 저장하지 못하면 인식하지 않는다.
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
    @MockitoBean private MealPhotoStorage storage;
    @MockitoBean private PhotoRecognitionClaims claims;
    @MockitoSpyBean private MealPhotoRecognitionWriter writer;

    private final PhotoRecognitionClaims.Claim claim = mock(PhotoRecognitionClaims.Claim.class);

    @BeforeEach
    void photoUrls() {
        given(claims.acquire(any())).willReturn(claim);
        given(storage.readUrl(anyString()))
                .willAnswer(invocation -> "https://photos.test/" + invocation.getArgument(0));
    }

    @Test
    void 일반_음식_인식은_ID가_작은_브랜드보다_대표_음식을_우선한다() {
        NutritionPer100g nutrition = NutritionPer100g.ZERO;
        Food brand =
                foodRepository.save(new Food("BRAND-FIRST", "테스트음식", nutrition, null, true, "업체A"));
        Food general =
                foodRepository.save(new Food("GENERAL-SECOND", "테스트음식", nutrition, null, true));
        assertThat(brand.getId()).isLessThan(general.getId());
        recognizes(food(1, "테스트음식"));
        MealPhotoRecognition recognition =
                service.recognize(MEMBER, null, PhotoFixtures.jpeg()).recognition();
        assertThat(recognition.getCandidates().getFirst().getFoodId()).isEqualTo(general.getId());
        assertThat(recognition.getCandidates().getFirst().getAmount())
                .isEqualTo(new FoodAmount(100));
    }

    @Test
    void 인식_이름과_같은_음식은_목록의_기준_중량과_영양으로_후보가_된다() {
        Food rice = foodRepository.save(food("쌀밥", 210, true));
        recognizes(food(1, "쌀밥"), food(2, "돼지고기김치찌개"));

        MealPhotoRecognition recognition =
                service.recognize(MEMBER, null, PhotoFixtures.jpeg()).recognition();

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
    void 제공을_멈춘_음식과_공백_외_글자가_다른_이름은_목록에_없는_음식이다() {
        foodRepository.save(food("김치", 50, false));
        foodRepository.save(food("김치찌개", 300, true));
        recognizes(food(1, "김치"), food(2, "돼지고기김치찌개"));

        MealPhotoRecognition recognition =
                service.recognize(MEMBER, null, PhotoFixtures.png()).recognition();

        assertThat(recognition.getCandidates())
                .allSatisfy(candidate -> assertThat(candidate.isListed()).isFalse());
    }

    @Test
    void 공백_없는_인식은_목록의_띄어쓴_음식과_중량과_영양을_쓴다() {
        Food listed = foodRepository.save(food("돼지고기 김치찌개", 300, true));
        recognizes(food(1, "돼지고기김치찌개"));

        RecognitionCandidate candidate =
                service.recognize(MEMBER, null, PhotoFixtures.jpeg())
                        .recognition()
                        .getCandidates()
                        .getFirst();

        assertThat(candidate.getFoodId()).isEqualTo(listed.getId());
        assertThat(candidate.getFoodName()).isEqualTo("돼지고기 김치찌개");
        assertThat(candidate.getAmount()).isEqualTo(new FoodAmount(300));
        assertThat(candidate.getNutritionPer100g()).isEqualTo(listed.getNutritionPer100g());
        assertThat(candidate.nutrition().kcal()).isEqualByComparingTo("390");
    }

    @Test
    void 인식_이름의_일반_공백과_탭과_전각_공백을_지워_찾는다() {
        Food listed = foodRepository.save(food("김치찌개", 300, true));
        for (String name : List.of("김치 찌개", "김치\t찌개", "김치\u3000찌개")) {
            recognizes(food(1, name));
            assertThat(
                            service.recognize(MEMBER, null, PhotoFixtures.jpeg())
                                    .recognition()
                                    .getCandidates()
                                    .getFirst()
                                    .getFoodId())
                    .isEqualTo(listed.getId());
        }
    }

    @Test
    void 정확히_같은_이름은_공백_제거_후보보다_우선한다() {
        Food spaced = foodRepository.save(food("치즈 케이크", 100, true));
        Food exact = foodRepository.save(food("치즈케이크", 200, true));
        assertThat(spaced.getId()).isLessThan(exact.getId());
        recognizes(food(1, "치즈케이크"), food(2, "알수없는음식"));

        assertThat(
                        service.recognize(MEMBER, null, PhotoFixtures.jpeg())
                                .recognition()
                                .getCandidates()
                                .getFirst()
                                .getFoodId())
                .isEqualTo(exact.getId());
    }

    @Test
    void 공백_제거_동률은_업체_없는_음식과_작은_ID를_반복해서_고른다() {
        Food brand =
                foodRepository.save(
                        new Food(
                                "BRAND-SPACED", "치 즈케이크", NutritionPer100g.ZERO, 100, true, "업체A"));
        Food first =
                foodRepository.save(
                        new Food("GENERAL-SPACED-1", "치즈 케이크", NutritionPer100g.ZERO, 200, true));
        Food second =
                foodRepository.save(
                        new Food("GENERAL-SPACED-2", "치즈케 이크", NutritionPer100g.ZERO, 300, true));
        assertThat(brand.getId()).isLessThan(first.getId());
        assertThat(first.getId()).isLessThan(second.getId());
        recognizes(food(1, "치즈케이크"));

        for (int i = 0; i < 2; i++) {
            assertThat(
                            service.recognize(MEMBER, null, PhotoFixtures.jpeg())
                                    .recognition()
                                    .getCandidates()
                                    .getFirst()
                                    .getFoodId())
                    .isEqualTo(first.getId());
        }
    }

    // S15P31E101-688 T1~T4b. 이름이 다른 라벨은 실제 리소스 대응표(meal/photo-label-foods.csv)로 음식을 찾는다.
    @Test
    void 이름이_다른_라벨은_대응표의_음식과_영양으로_연결된다() {
        Food salad = foodRepository.save(listed("D114-640320000-0001", "채소 샐러드", 150, true));
        recognizes(food(1, "그린샐러드"));

        RecognitionCandidate candidate = firstCandidate();

        assertThat(candidate.getFoodId()).isEqualTo(salad.getId());
        assertThat(candidate.getFoodName()).isEqualTo("채소 샐러드");
        assertThat(candidate.getAmount()).isEqualTo(new FoodAmount(150));
        assertThat(candidate.getNutritionPer100g()).isEqualTo(salad.getNutritionPer100g());
        assertThat(candidate.nutrition().kcal()).isEqualByComparingTo("195");
    }

    @Test
    void 대응표에_없는_라벨은_음식_없이_온다() {
        foodRepository.save(listed("D114-640320000-0001", "채소 샐러드", 150, true));
        recognizes(food(1, "대응표에없는음식"));

        RecognitionCandidate candidate = firstCandidate();

        assertThat(candidate.isListed()).isFalse();
        assertThat(candidate.getFoodId()).isNull();
        assertThat(candidate.getFoodName()).isEqualTo("대응표에없는음식");
        assertThat(candidate.getAmount()).isEqualTo(FoodAmount.ZERO);
    }

    @Test
    void 대응표_음식이_제공을_멈췄으면_연결하지_않는다() {
        foodRepository.save(listed("D114-640320000-0001", "채소 샐러드", 150, false));
        recognizes(food(1, "그린샐러드"));

        assertThat(firstCandidate().isListed()).isFalse();
    }

    @Test
    void 이름이_같은_음식이_있으면_대응표보다_우선한다() {
        foodRepository.save(listed("D114-640320000-0001", "채소 샐러드", 150, true));
        Food exact = foodRepository.save(listed("S-GREEN", "그린샐러드", 200, true));
        recognizes(food(1, "그린샐러드"));

        assertThat(firstCandidate().getFoodId()).isEqualTo(exact.getId());
    }

    @Test
    void 공백만_다른_음식이_있으면_대응표보다_우선한다() {
        foodRepository.save(listed("D114-640320000-0001", "채소 샐러드", 150, true));
        Food spaced = foodRepository.save(listed("S-GREEN", "그린 샐러드", 200, true));
        recognizes(food(1, "그린샐러드"));

        assertThat(firstCandidate().getFoodId()).isEqualTo(spaced.getId());
    }

    // S15P31E101-688 T7·T8(리뷰 R1 F1, R2 F1). 여러 라벨이 한 음식을 가리켜도 인식이 실패하지 않는다.
    @Test
    void 같은_음식에_대응한_두_라벨은_앞_순위_후보만_남는다() {
        Food pizza = foodRepository.save(listed("D302-120000000-0001", "고구마피자 (밀키트)", 300, true));
        recognizes(food(1, "고구마피자(씬)"), food(2, "고구마피자(팬)"), food(3, "대응표에없는음식"));

        MealPhotoRecognition recognition =
                service.recognize(MEMBER, null, PhotoFixtures.jpeg()).recognition();

        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.RECOGNIZED);
        assertThat(recognition.getCandidates())
                .extracting(RecognitionCandidate::getRank, RecognitionCandidate::getFoodId)
                .containsExactly(tuple(1, pizza.getId()), tuple(2, null));
    }

    @Test
    void 대응_라벨_뒤에_같은_음식_이름이_와도_인식이_실패하지_않는다() {
        Food kimbap = foodRepository.save(listed("D101-007000000-0001", "김밥", 250, true));
        recognizes(food(1, "꼬마김밥"), food(2, "김밥"));

        MealPhotoRecognition recognition =
                service.recognize(MEMBER, null, PhotoFixtures.jpeg()).recognition();

        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.RECOGNIZED);
        assertThat(recognition.getCandidates())
                .extracting(RecognitionCandidate::getRank, RecognitionCandidate::getFoodId)
                .containsExactly(tuple(1, kimbap.getId()));
    }

    // S15P31E101-688 T9(리뷰 R2 재확인). 대응으로 빠질 후보의 계약 위반도 가려지지 않는다.
    @Test
    void 빠질_후보의_순위가_어긋나도_INVALID_RESPONSE_실패다() {
        foodRepository.save(listed("D302-120000000-0001", "고구마피자 (밀키트)", 300, true));
        recognizes(food(1, "고구마피자(씬)"), food(3, "고구마피자(팬)"));

        MealPhotoRecognition recognition =
                service.recognize(MEMBER, null, PhotoFixtures.jpeg()).recognition();

        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.FAILED);
        assertThat(recognition.getFailureReason()).isEqualTo(RecognitionFailure.INVALID_RESPONSE);
    }

    @Test
    void 공백_제거로_같아도_비활성_음식은_목록에_없는_음식이다() {
        foodRepository.save(food("김치 찌개", 300, false));
        recognizes(food(1, "김치찌개"));

        RecognitionCandidate candidate =
                service.recognize(MEMBER, null, PhotoFixtures.jpeg())
                        .recognition()
                        .getCandidates()
                        .getFirst();
        assertThat(candidate.isListed()).isFalse();
        assertThat(candidate.getAmount()).isEqualTo(FoodAmount.ZERO);
        assertThat(candidate.getNutritionPer100g()).isEqualTo(NutritionPer100g.ZERO);
    }

    // S15P31E101-328 T5
    @Test
    void 인식_서버와_저장소는_GPS를_지운_사진을_받는다() {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        byte[] source = ExifFixtures.jpegWithGps();
        byte[] withoutGps = PhotoGpsRemover.remove(source, PhotoFormat.JPEG);
        assertThat(ExifFixtures.hasGpsValue(withoutGps)).isFalse();

        MealPhotoRecognition recognition = service.recognize(MEMBER, null, source).recognition();
        flushAndClear();

        then(recognizer).should().recognize(withoutGps, PhotoFormat.JPEG);
        then(storage)
                .should()
                .store(
                        eq(recognition.getPhoto().getObjectKey()),
                        eq(withoutGps),
                        eq(PhotoFormat.JPEG));
    }

    // S15P31E101-387 T6
    @Test
    void storesGpsFreePhotoBeforeRecognition() {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        byte[] withoutGps = PhotoGpsRemover.remove(ExifFixtures.jpegWithGps(), PhotoFormat.JPEG);

        PhotoRecognitionResult result = service.recognize(MEMBER, null, ExifFixtures.jpegWithGps());
        flushAndClear();

        String key = result.recognition().getPhoto().getObjectKey();
        assertThat(key).startsWith("meal-photos/").endsWith(".jpeg");
        assertThat(result.photoUrl()).isEqualTo("https://photos.test/" + key);
        InOrder order = inOrder(storage, recognizer);
        order.verify(storage).store(key, withoutGps, PhotoFormat.JPEG);
        order.verify(recognizer).recognize(withoutGps, PhotoFormat.JPEG);
        PhotoRecognitionResult read = service.get(MEMBER, result.recognition().getId());
        assertThat(read.recognition().getPhoto().getObjectKey()).isEqualTo(key);
        assertThat(read.recognition().getPhoto().getContent()).isNull();
        assertThat(read.photoUrl()).isEqualTo("https://photos.test/" + key);
    }

    // S15P31E101-387 T7
    @Test
    void storageFailureSkipsRecognitionAndRecord() {
        willThrow(new BusinessException(ErrorCode.MEAL_PHOTO_STORAGE_UNAVAILABLE))
                .given(storage)
                .store(anyString(), any(), any());
        long before = recognitionCount();

        assertError(
                () -> service.recognize(MEMBER, null, PhotoFixtures.jpeg()),
                ErrorCode.MEAL_PHOTO_STORAGE_UNAVAILABLE);

        then(recognizer).should(never()).recognize(any(), any());
        assertThat(recognitionCount()).isEqualTo(before);
    }

    @Test
    void 인식에_실패해도_사진과_이유가_남는다() {
        given(recognizer.recognize(any(), any()))
                .willReturn(new Failed(RecognitionFailure.TIMEOUT));

        MealPhotoRecognition recognition =
                service.recognize(MEMBER, null, PhotoFixtures.webp()).recognition();
        flushAndClear();

        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.FAILED);
        assertThat(recognition.getFailureReason()).isEqualTo(RecognitionFailure.TIMEOUT);
        assertThat(recognition.getCandidates()).isEmpty();
        then(storage).should().store(anyString(), eq(PhotoFixtures.webp()), eq(PhotoFormat.WEBP));
    }

    @Test
    void 계약에_맞지_않는_인식_결과는_사진을_남기고_INVALID_RESPONSE_실패다() {
        recognizes(food(1, "김밥"), food(2, "김밥"));

        MealPhotoRecognition recognition =
                service.recognize(MEMBER, null, PhotoFixtures.jpeg()).recognition();

        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.FAILED);
        assertThat(recognition.getFailureReason()).isEqualTo(RecognitionFailure.INVALID_RESPONSE);
        assertThat(recognition.getId()).isNotNull();
    }

    @Test
    void 신뢰도가_순위와_반대로_온_인식_결과도_INVALID_RESPONSE_실패다() {
        recognizes(
                new RecognizedFood(1, "01", "김밥", new BigDecimal("0.1")),
                new RecognizedFood(2, "02", "라면", new BigDecimal("0.9")));

        MealPhotoRecognition recognition =
                service.recognize(MEMBER, null, PhotoFixtures.jpeg()).recognition();

        assertThat(recognition.getStatus()).isEqualTo(RecognitionStatus.FAILED);
        assertThat(recognition.getFailureReason()).isEqualTo(RecognitionFailure.INVALID_RESPONSE);
        assertThat(recognition.getCandidates()).isEmpty();
        then(storage).should().store(anyString(), eq(PhotoFixtures.jpeg()), eq(PhotoFormat.JPEG));
    }

    @Test
    void 받을_수_없는_사진이면_인식_서버를_부르지_않는다() {
        assertError(() -> service.recognize(MEMBER, null, new byte[0]), ErrorCode.INVALID_INPUT);
        assertError(
                () -> service.recognize(MEMBER, null, PhotoFixtures.gif()),
                ErrorCode.UNSUPPORTED_MEDIA_TYPE);
        assertError(
                () -> service.recognize(MEMBER, null, PhotoFixtures.jpeg(10 * 1024 * 1024 + 1)),
                ErrorCode.CONTENT_TOO_LARGE);

        then(recognizer).should(never()).recognize(any(), any());
        then(storage).should(never()).store(anyString(), any(), any());
    }

    @Test
    void 다른_회원의_사진_인식과_사진은_찾을_수_없다() {
        given(recognizer.recognize(any(), any()))
                .willReturn(new Failed(RecognitionFailure.UNAVAILABLE));
        long id = service.recognize(MEMBER, null, PhotoFixtures.jpeg()).recognition().getId();
        flushAndClear();

        assertThat(service.get(MEMBER, id).recognition().getId()).isEqualTo(id);
        assertError(() -> service.get(MEMBER + 1, id), ErrorCode.NOT_FOUND);
        assertError(() -> service.get(MEMBER, id + 1000), ErrorCode.NOT_FOUND);
    }

    // 플랜 S15P31E101-283 T18. 탈퇴로 회원 ID가 지워진 사진 인식은 누구도 회원 조회로 읽지 못한다
    @Test
    void 회원_ID가_없는_사진_인식은_조회와_사진_조회가_되지_않는다() {
        given(recognizer.recognize(any(), any()))
                .willReturn(new Failed(RecognitionFailure.UNAVAILABLE));
        long id = service.recognize(MEMBER, null, PhotoFixtures.jpeg()).recognition().getId();
        flushAndClear();

        recognitionRepository.clearMemberId(MEMBER);

        assertError(() -> service.get(MEMBER, id), ErrorCode.NOT_FOUND);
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

        service.recognize(MEMBER, null, PhotoFixtures.jpeg()).recognition();

        assertThat(inTransaction).isFalse();
    }

    // S15P31E101-387 T15. 기록이 실패하면 저장소에 남은 사진의 키를 로그로 남기고 예외는 그대로 올린다(플랜 D3, 리뷰 R2 F5)
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void recordFailureLogsOrphanKey(CapturedOutput output) {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        willThrow(new IllegalStateException("기록 실패"))
                .given(writer)
                .record(anyLong(), any(), any(), any());
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);

        assertThatThrownBy(() -> service.recognize(MEMBER, null, PhotoFixtures.jpeg()))
                .isInstanceOf(IllegalStateException.class);

        then(storage).should().store(key.capture(), any(), any());
        assertThat(output).contains("key=" + key.getValue());
    }

    // S15P31E101-719 T1(서비스). 같은 회원이 같은 요청 식별 값으로 다시 보내면 저장소와 인식 서버를 다시 부르지 않는다
    @Test
    void 같은_요청_식별_값의_다시_보내기는_기존_사진_인식을_돌려준다() {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        UUID clientUuid = UUID.randomUUID();

        PhotoRecognitionResult first = service.recognize(MEMBER, clientUuid, PhotoFixtures.jpeg());
        entityManager.flush();
        entityManager.clear();
        PhotoRecognitionResult again = service.recognize(MEMBER, clientUuid, PhotoFixtures.jpeg());

        assertThat(first.created()).isTrue();
        assertThat(again.created()).isFalse();
        assertThat(again.recognition().getId()).isEqualTo(first.recognition().getId());
        assertThat(again.photoUrl()).isEqualTo(first.photoUrl());
        then(storage).should(times(1)).store(anyString(), any(), any());
        then(recognizer).should(times(1)).recognize(any(), any());
    }

    // S15P31E101-719 T2(서비스). 다른 회원이 쓴 값은 사진을 저장하기 전에 거절한다
    @Test
    void 다른_회원이_쓴_요청_식별_값은_저장하기_전에_CONFLICT다() {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        UUID clientUuid = UUID.randomUUID();
        service.recognize(MEMBER, clientUuid, PhotoFixtures.jpeg());

        assertThatThrownBy(() -> service.recognize(MEMBER + 1, clientUuid, PhotoFixtures.jpeg()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        then(storage).should(times(1)).store(anyString(), any(), any());
    }

    // S15P31E101-719 T5. 같은 값의 첫 요청이 동시에 와 기록이 유일 제약에 걸리면 먼저 기록된 사진 인식을 돌려준다
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void 동시에_온_같은_요청_식별_값은_먼저_기록된_사진_인식을_돌려준다(CapturedOutput output) {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        UUID clientUuid = UUID.randomUUID();
        AtomicReference<MealPhotoRecognition> winner = new AtomicReference<>();
        // 이 요청이 조회한 뒤 기록하기 전에 다른 요청이 같은 값을 먼저 기록한 상황이다
        willAnswer(
                        invocation -> {
                            winner.set(
                                    recognitionRepository.save(
                                            MealPhotoRecognition.failed(
                                                            MEMBER,
                                                            MealPhoto.of(PhotoFixtures.png()),
                                                            RecognitionFailure.ERROR)
                                                    .requestedAs(clientUuid)));
                            throw new DataIntegrityViolationException(
                                    "uk_meal_photo_recognition_client_uuid");
                        })
                .given(writer)
                .record(anyLong(), any(), any(), any());
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);

        PhotoRecognitionResult result = service.recognize(MEMBER, clientUuid, PhotoFixtures.jpeg());

        assertThat(result.created()).isFalse();
        assertThat(result.recognition().getId()).isEqualTo(winner.get().getId());
        then(storage).should().store(key.capture(), any(), any());
        assertThat(output).contains("key=" + key.getValue());
    }

    // 같은 값의 앞 요청을 기다린 뒤 실행권을 잡으면, 앞 요청이 기록한 사진 인식을 돌려주고 저장소와 인식 서버를 부르지 않는다
    @Test
    void 기다리는_동안_기록된_사진_인식을_돌려주고_인식하지_않는다() {
        UUID clientUuid = UUID.randomUUID();
        AtomicReference<MealPhotoRecognition> first = new AtomicReference<>();
        given(claims.acquire(clientUuid))
                .willAnswer(
                        invocation -> {
                            first.set(
                                    recognitionRepository.save(
                                            MealPhotoRecognition.failed(
                                                            MEMBER,
                                                            MealPhoto.of(PhotoFixtures.png()),
                                                            RecognitionFailure.ERROR)
                                                    .requestedAs(clientUuid)));
                            return claim;
                        });

        PhotoRecognitionResult result = service.recognize(MEMBER, clientUuid, PhotoFixtures.jpeg());

        assertThat(result.created()).isFalse();
        assertThat(result.recognition().getId()).isEqualTo(first.get().getId());
        then(storage).should(never()).store(anyString(), any(), any());
        then(recognizer).should(never()).recognize(any(), any());
        then(claim).should().close();
    }

    // 실행권은 기록까지 마친 뒤에 놓는다. 먼저 놓으면 기다리던 요청이 기록을 보지 못하고 다시 인식한다
    @Test
    void 실행권은_기록한_뒤에_놓는다() {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        UUID clientUuid = UUID.randomUUID();

        service.recognize(MEMBER, clientUuid, PhotoFixtures.jpeg());

        InOrder order = inOrder(claims, storage, recognizer, writer, claim);
        order.verify(claims).acquire(clientUuid);
        order.verify(storage).store(anyString(), any(), any());
        order.verify(recognizer).recognize(any(), any());
        order.verify(writer).record(anyLong(), eq(clientUuid), any(), any());
        order.verify(claim).close();
    }

    @Test
    void 저장소에_쓰지_못해도_실행권을_놓는다() {
        willThrow(new BusinessException(ErrorCode.MEAL_PHOTO_STORAGE_UNAVAILABLE))
                .given(storage)
                .store(anyString(), any(), any());

        assertError(
                () -> service.recognize(MEMBER, UUID.randomUUID(), PhotoFixtures.jpeg()),
                ErrorCode.MEAL_PHOTO_STORAGE_UNAVAILABLE);

        then(claim).should().close();
    }

    @Test
    void 요청_식별_값이_없거나_이미_기록됐으면_실행권을_잡지_않는다() {
        given(recognizer.recognize(any(), any())).willReturn(new Failed(RecognitionFailure.ERROR));
        UUID clientUuid = UUID.randomUUID();
        service.recognize(MEMBER, null, PhotoFixtures.jpeg());
        then(claims).should(never()).acquire(any());

        service.recognize(MEMBER, clientUuid, PhotoFixtures.jpeg());
        service.recognize(MEMBER, clientUuid, PhotoFixtures.jpeg());

        then(claims).should(times(1)).acquire(clientUuid);
    }

    private void recognizes(RecognizedFood... foods) {
        given(recognizer.recognize(any(), any()))
                .willReturn(
                        new Recognized(
                                MODEL.name(),
                                MODEL.version(),
                                MODEL.stage(),
                                List.of(
                                        FoodPhotoRecognizer.RecognizedRegion.wholePhoto(
                                                List.of(foods)))));
    }

    private static RecognizedFood food(int rank, String name) {
        return new RecognizedFood(rank, "0" + rank, name, new BigDecimal("0.4"));
    }

    private RecognitionCandidate firstCandidate() {
        return service.recognize(MEMBER, null, PhotoFixtures.jpeg())
                .recognition()
                .getCandidates()
                .getFirst();
    }

    private static Food food(String name, int servingGrams, boolean active) {
        return listed("S-" + name, name, servingGrams, active);
    }

    private static Food listed(String sourceId, String name, int servingGrams, boolean active) {
        return new Food(
                sourceId,
                name,
                new NutritionPer100g(
                        new BigDecimal("130"),
                        new BigDecimal("28.1"),
                        new BigDecimal("2.5"),
                        new BigDecimal("0.3")),
                servingGrams,
                active);
    }

    private long recognitionCount() {
        return entityManager
                .createQuery("select count(r) from MealPhotoRecognition r", Long.class)
                .getSingleResult();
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
