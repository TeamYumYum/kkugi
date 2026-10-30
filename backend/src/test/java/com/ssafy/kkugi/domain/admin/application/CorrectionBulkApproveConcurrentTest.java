package com.ssafy.kkugi.domain.admin.application;

import static org.assertj.core.api.Assertions.assertThat;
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
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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

// 플랜 S15P31E101-316 T6·T7. 일괄 승인이 단건 검수와 같은 쌍에 겹쳐도 결과는 하나이고, 일괄 쪽이 지면 건너뛴 건수가 된다(D6).
// 쌍마다 따로 커밋되는지 봐야 하므로 테스트를 트랜잭션으로 감싸지 않고, 만든 행은 끝나고 SQL로 지운다.
@SpringBootTest
class CorrectionBulkApproveConcurrentTest {

    private static final long MEMBER = 9405L;

    @Autowired private CorrectionBulkApproveService bulkService;
    @Autowired private CorrectionReviewCommandService reviewService;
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

    // T6
    @Test
    void 단건_반려와_동시에_들어와도_결과는_하나다() throws Exception {
        long id = committedPair();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<CorrectionBulkApproveService.Result> bulk =
                    executor.submit(
                            () -> {
                                start.await();
                                return bulkService.approve(List.of(id), 9);
                            });
            Future<ErrorCode> single =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    reviewService.review(
                                            id,
                                            10,
                                            ReviewDecision.REJECTED,
                                            RejectReason.WRONG_VALUE);
                                    return null;
                                } catch (BusinessException e) {
                                    return e.getErrorCode();
                                }
                            });
            start.countDown();

            CorrectionBulkApproveService.Result result = bulk.get(10, TimeUnit.SECONDS);
            ErrorCode singleOutcome = single.get(10, TimeUnit.SECONDS);

            assertThat(reviewCount(id)).isEqualTo(1L);
            ReviewDecision saved =
                    reviewRepository.findByPhotoRecognitionId(id).orElseThrow().getDecision();
            if (saved == ReviewDecision.APPROVED) {
                assertThat(result).isEqualTo(new CorrectionBulkApproveService.Result(1, 0));
                assertThat(singleOutcome).isEqualTo(ErrorCode.ADMIN_ALREADY_REVIEWED);
            } else {
                assertThat(result).isEqualTo(new CorrectionBulkApproveService.Result(0, 1));
                assertThat(singleOutcome).isNull();
            }
        } finally {
            executor.shutdownNow();
        }
    }

    // T7. 두 요청이 모두 중복 확인을 지난 상황을 대역 저장소로 만든다. 저장만 실제 DB에서 유일 키에 막힌다
    @Test
    void 중복_확인을_지나도_유일_키에_막히면_건너뛴다() {
        long id = committedPair();
        transactionTemplate.executeWithoutResult(
                status -> reviewRepository.saveAndFlush(CorrectionReview.approve(id, 9)));
        CorrectionReviewRepository blind =
                mock(
                        CorrectionReviewRepository.class,
                        AdditionalAnswers.delegatesTo(reviewRepository));
        doReturn(Optional.empty()).when(blind).findByPhotoRecognitionId(anyLong());
        // 직접 만든 단건 서비스에는 트랜잭션 프록시가 없으므로, 쌍마다 트랜잭션을 여는 실제 동작을 대역에서 흉내 낸다
        CorrectionReviewCommandService racing =
                new CorrectionReviewCommandService(mealPairs, blind) {
                    @Override
                    public CorrectionReview review(
                            long photoRecognitionId,
                            long reviewerId,
                            ReviewDecision decision,
                            RejectReason reason) {
                        return transactionTemplate.execute(
                                status ->
                                        super.review(
                                                photoRecognitionId, reviewerId, decision, reason));
                    }
                };

        CorrectionBulkApproveService.Result result =
                new CorrectionBulkApproveService(racing).approve(List.of(id), 10);

        assertThat(result).isEqualTo(new CorrectionBulkApproveService.Result(0, 1));
        assertThat(reviewCount(id)).isEqualTo(1L);
        assertThat(reviewRepository.findByPhotoRecognitionId(id).orElseThrow().getReviewerId())
                .isEqualTo(9L);
    }

    // T8. 실제 빈으로 쌍마다 따로 커밋되는지 본다. 일괄 서비스가 트랜잭션 하나로 묶이면 건너뛴 쌍 때문에 전체가 되돌려져 실패한다
    @Test
    void 건너뛴_쌍이_있어도_앞뒤의_승인은_따로_커밋된다() {
        long first = committedPair();
        long reviewed = committedPair();
        long last = committedPair();
        transactionTemplate.executeWithoutResult(
                status -> reviewRepository.saveAndFlush(CorrectionReview.approve(reviewed, 10)));

        CorrectionBulkApproveService.Result result =
                bulkService.approve(List.of(first, reviewed, last), 9);

        assertThat(result).isEqualTo(new CorrectionBulkApproveService.Result(2, 1));
        assertThat(reviewCount(first)).isEqualTo(1L);
        assertThat(reviewCount(last)).isEqualTo(1L);
        assertThat(
                        reviewRepository
                                .findByPhotoRecognitionId(reviewed)
                                .orElseThrow()
                                .getReviewerId())
                .isEqualTo(10L);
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
