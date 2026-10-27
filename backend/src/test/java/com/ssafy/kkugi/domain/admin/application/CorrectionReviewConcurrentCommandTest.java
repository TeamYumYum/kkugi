package com.ssafy.kkugi.domain.admin.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import com.ssafy.kkugi.domain.admin.model.CorrectionReview;
import com.ssafy.kkugi.domain.admin.model.CorrectionReviewRepository;
import com.ssafy.kkugi.domain.admin.model.RejectReason;
import com.ssafy.kkugi.domain.admin.model.ReviewDecision;
import com.ssafy.kkugi.domain.meal.application.MealCorrectionPairQueryService;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhotoReference;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.meal.model.RecognitionModel;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-204 T10·T11. 두 관리자가 같은 쌍을 동시에 검수해도 결과는 하나이고 늦은 쪽은 409가 된다(D8).
// 두 트랜잭션이 커밋된 쌍을 봐야 하므로 테스트를 트랜잭션으로 감싸지 않고, 만든 행은 끝나고 SQL로 지운다.
@SpringBootTest
class CorrectionReviewConcurrentCommandTest {

    private static final long MEMBER = 9403L;

    @Autowired private CorrectionReviewCommandService service;
    @Autowired private MealCorrectionPairQueryService mealPairs;
    @Autowired private CorrectionReviewRepository reviewRepository;
    @Autowired private MealRepository mealRepository;
    @Autowired private MealPhotoRecognitionRepository recognitionRepository;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanUp() {
        List<Long> photoIds =
                jdbcTemplate.queryForList(
                        "SELECT photo_id FROM meal_photo_recognition WHERE member_id = ?",
                        Long.class,
                        MEMBER);
        jdbcTemplate.update(
                "DELETE FROM correction_review WHERE photo_recognition_id IN"
                        + " (SELECT id FROM meal_photo_recognition WHERE member_id = ?)",
                MEMBER);
        jdbcTemplate.update(
                "DELETE FROM meal_item WHERE meal_id IN (SELECT id FROM meal WHERE member_id = ?)",
                MEMBER);
        jdbcTemplate.update("DELETE FROM meal WHERE member_id = ?", MEMBER);
        jdbcTemplate.update(
                "DELETE FROM meal_photo_recognition_candidate WHERE recognition_id IN"
                        + " (SELECT id FROM meal_photo_recognition WHERE member_id = ?)",
                MEMBER);
        jdbcTemplate.update("DELETE FROM meal_photo_recognition WHERE member_id = ?", MEMBER);
        for (long photoId : photoIds) {
            jdbcTemplate.update("DELETE FROM meal_photo WHERE id = ?", photoId);
        }
    }

    // T10. 두 요청이 모두 중복 확인을 지난 상황을 대역 저장소로 만든다. 저장만 실제 DB에서 유일 키에 막힌다.
    @Test
    void 중복_확인을_지나도_유일_키에_막히면_409이고_처음_결과가_남는다() {
        long id = committedPair();
        transactionTemplate.executeWithoutResult(
                status -> reviewRepository.saveAndFlush(CorrectionReview.approve(id, 9)));
        CorrectionReviewRepository blind =
                mock(
                        CorrectionReviewRepository.class,
                        AdditionalAnswers.delegatesTo(reviewRepository));
        doReturn(Optional.empty()).when(blind).findByPhotoRecognitionId(anyLong());
        CorrectionReviewCommandService racing =
                new CorrectionReviewCommandService(mealPairs, blind);

        assertThatThrownBy(
                        () ->
                                transactionTemplate.executeWithoutResult(
                                        status ->
                                                racing.review(
                                                        id,
                                                        10,
                                                        ReviewDecision.REJECTED,
                                                        RejectReason.OTHER)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ADMIN_ALREADY_REVIEWED);
        assertThat(reviewCount(id)).isEqualTo(1L);
        CorrectionReview saved = reviewRepository.findByPhotoRecognitionId(id).orElseThrow();
        assertThat(saved.getReviewerId()).isEqualTo(9L);
        assertThat(saved.getDecision()).isEqualTo(ReviewDecision.APPROVED);
    }

    // T11
    @Test
    void 두_관리자가_동시에_검수하면_하나만_저장되고_나머지는_409다() throws Exception {
        long id = committedPair();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<ErrorCode>> results =
                    List.of(
                            executor.submit(review(start, id, 9, ReviewDecision.APPROVED, null)),
                            executor.submit(
                                    review(
                                            start,
                                            id,
                                            10,
                                            ReviewDecision.REJECTED,
                                            RejectReason.WRONG_VALUE)));
            start.countDown();

            List<ErrorCode> outcomes = new ArrayList<>();
            for (Future<ErrorCode> result : results) {
                outcomes.add(result.get(10, TimeUnit.SECONDS));
            }

            assertThat(outcomes).containsExactlyInAnyOrder(null, ErrorCode.ADMIN_ALREADY_REVIEWED);
            assertThat(reviewCount(id)).isEqualTo(1L);
        } finally {
            executor.shutdownNow();
        }
    }

    /** 저장에 성공하면 null, 업무 오류면 그 코드. 다른 실패는 그대로 던진다. */
    private Callable<ErrorCode> review(
            CountDownLatch start,
            long id,
            long reviewerId,
            ReviewDecision decision,
            RejectReason reason) {
        return () -> {
            start.await();
            try {
                service.review(id, reviewerId, decision, reason);
                return null;
            } catch (BusinessException e) {
                return e.getErrorCode();
            }
        };
    }

    private long committedPair() {
        LocalDateTime eatenAt = LocalDateTime.of(2021, 1, 15, 12, 0);
        return transactionTemplate.execute(
                status -> {
                    MealPhotoRecognition recognition =
                            recognitionRepository.save(
                                    MealPhotoRecognition.recognized(
                                            MEMBER,
                                            MealPhoto.of(PhotoFixtures.jpeg()),
                                            new RecognitionModel(
                                                    "nyamnyam-vision", "3", "Production"),
                                            List.of(
                                                    RecognitionCandidate.unlisted(
                                                            1,
                                                            "01",
                                                            new BigDecimal("0.9"),
                                                            "쌀밥"))));
                    mealRepository.save(
                            Meal.record(
                                    UUID.randomUUID().toString(),
                                    MEMBER,
                                    1,
                                    eatenAt,
                                    MealType.LUNCH,
                                    List.of(MealItem.unlisted("쌀밥").fromCandidate(1)),
                                    MealPhotoReference.of(recognition),
                                    eatenAt));
                    return recognition.getId();
                });
    }

    private long reviewCount(long id) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM correction_review WHERE photo_recognition_id = ?",
                Long.class,
                id);
    }
}
