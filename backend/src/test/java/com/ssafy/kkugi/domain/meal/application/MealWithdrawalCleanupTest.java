package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhotoReference;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-290 T2·T3. 탈퇴 처리(핸들러)가 끝난 뒤 늦게 커밋된 식사·사진 인식이 정리 작업 한 번으로 정책대로 정리되는지 실제 H2와 실제 커밋으로
// 확인한다. 회원 행은 Member 코드를 거치지 않고 SQL로 만든다. 이 테스트만 쓰는 회원 ID를 쓰고, 만든 행은 끝나고 ID로 지운다.
@SpringBootTest
class MealWithdrawalCleanupTest {

    /** 정리 창 안에 탈퇴한 회원 */
    private static final long A = 9_290_101L;

    /** 탈퇴하지 않은 회원 */
    private static final long B = 9_290_102L;

    /** 정리 창(7일) 밖에 탈퇴한 회원 */
    private static final long C = 9_290_103L;

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime EATEN = LocalDateTime.of(2026, 10, 20, 12, 0);

    @Autowired private MealWithdrawalCleanupScheduler cleanup;
    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MealRepository mealRepository;
    @Autowired private MealPhotoRecognitionRepository recognitionRepository;

    private final List<Long> mealIds = new ArrayList<>();
    private final List<Long> recognitionIds = new ArrayList<>();

    private long lateRecognition;
    private long latePhotoMeal;
    private long lateSearchMeal;
    private long outsideWindowMeal;
    private List<Long> otherMeals;
    private long otherRecognition;

    @BeforeEach
    void seed() {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        insertMember(A, "DEACTIVATED", now.minusHours(1));
        insertMember(B, "ACTIVE", null);
        insertMember(C, "DEACTIVATED", now.minusDays(8));

        // 탈퇴가 커밋되고 핸들러가 정리를 마친 뒤에
        transactionTemplate.executeWithoutResult(
                status -> eventPublisher.publishEvent(new MemberWithdrawn(A)));

        // 탈퇴 전에 시작한 저장이 늦게 커밋되어 A의 회원 ID가 붙은 행이 생긴다
        transactionTemplate.executeWithoutResult(
                status -> {
                    MealPhotoRecognition recognition = recognized(A);
                    lateRecognition = recognition.getId();
                    latePhotoMeal =
                            meal(A, recognition, MealItem.unlisted("쌀밥").fromCandidate(1, 1))
                                    .getId();
                    lateSearchMeal = meal(A, null, searched()).getId();
                    outsideWindowMeal = meal(C, null, searched()).getId();

                    MealPhotoRecognition other = recognized(B);
                    otherRecognition = other.getId();
                    otherMeals =
                            List.of(
                                    meal(B, other, MealItem.unlisted("쌀밥").fromCandidate(1, 1))
                                            .getId(),
                                    meal(B, null, searched()).getId());
                });
    }

    @AfterEach
    void cleanUp() {
        String meals = in(mealIds);
        jdbc.update("delete from meal_item where meal_id in " + meals);
        jdbc.update("delete from meal where id in " + meals);
        String recognitions = in(recognitionIds);
        List<Long> photoIds =
                jdbc.queryForList(
                        "select photo_id from meal_photo_recognition where id in " + recognitions,
                        Long.class);
        jdbc.update(
                "delete from meal_photo_recognition_candidate where recognition_id in "
                        + recognitions);
        jdbc.update("delete from meal_photo_recognition where id in " + recognitions);
        if (!photoIds.isEmpty()) {
            jdbc.update("delete from meal_photo where id in " + in(photoIds));
        }
        jdbc.update("delete from member where id in " + in(List.of(A, B, C)));
    }

    // T2
    @Test
    void 핸들러_뒤에_생긴_탈퇴_회원_행을_한번에_정리한다() {
        assertThat(memberIdOf("meal_photo_recognition", lateRecognition)).isEqualTo(A);
        assertThat(mealRows(List.of(latePhotoMeal, lateSearchMeal))).hasSize(2);
        List<Map<String, Object>> photoItemsBefore = itemRows(List.of(latePhotoMeal));
        int candidatesBefore = candidateCount(lateRecognition);
        assertThat(photoCount(lateRecognition)).isOne();

        cleanup.daily();

        assertThat(memberIdOf("meal_photo_recognition", lateRecognition)).isNull();
        assertThat(memberIdOf("meal", latePhotoMeal)).isNull();
        assertThat(itemRows(List.of(latePhotoMeal))).isEqualTo(photoItemsBefore).hasSize(1);
        assertThat(candidateCount(lateRecognition)).isEqualTo(candidatesBefore).isOne();
        // 보관 대상 사진은 지우지 않는다(REQ-NF-09)
        assertThat(photoCount(lateRecognition)).isOne();
        assertThat(mealRows(List.of(lateSearchMeal))).isEmpty();
        assertThat(itemRows(List.of(lateSearchMeal))).isEmpty();
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from meal where member_id = ?", Long.class, A))
                .isZero();
        // 정리 창 밖의 탈퇴 회원은 건드리지 않는다
        assertThat(memberIdOf("meal", outsideWindowMeal)).isEqualTo(C);
        assertThat(itemRows(List.of(outsideWindowMeal))).hasSize(1);
    }

    // T3
    @Test
    void 탈퇴하지_않은_회원의_데이터는_그대로다() {
        List<Map<String, Object>> mealsBefore = mealRows(otherMeals);
        List<Map<String, Object>> itemsBefore = itemRows(otherMeals);

        cleanup.daily();

        assertThat(mealRows(otherMeals)).isEqualTo(mealsBefore).hasSize(2);
        assertThat(itemRows(otherMeals)).isEqualTo(itemsBefore).hasSize(2);
        assertThat(memberIdOf("meal_photo_recognition", otherRecognition)).isEqualTo(B);
        assertThat(mealsBefore)
                .extracting(row -> ((Number) row.get("member_id")).longValue())
                .containsOnly(B);
    }

    private void insertMember(long id, String status, LocalDateTime deactivatedAt) {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        jdbc.update(
                "insert into member (id, status, role, deactivated_at, created_at, updated_at)"
                        + " values (?, ?, 'USER', ?, ?, ?)",
                id,
                status,
                deactivatedAt,
                now,
                now);
    }

    private Long memberIdOf(String table, long id) {
        return jdbc.queryForObject(
                "select member_id from " + table + " where id = ?", Long.class, id);
    }

    private int candidateCount(long recognitionId) {
        return jdbc.queryForObject(
                "select count(*) from meal_photo_recognition_candidate where recognition_id = ?",
                Integer.class,
                recognitionId);
    }

    private int photoCount(long recognitionId) {
        return jdbc.queryForObject(
                "select count(*) from meal_photo p join meal_photo_recognition r on r.photo_id = p.id"
                        + " where r.id = ?",
                Integer.class,
                recognitionId);
    }

    private List<Map<String, Object>> mealRows(Collection<Long> ids) {
        return jdbc.queryForList(
                "select id, client_uuid, member_id, photo_recognition_id, eaten_at, deleted_at,"
                        + " version from meal where id in "
                        + in(ids)
                        + " order by id");
    }

    private List<Map<String, Object>> itemRows(Collection<Long> ids) {
        return jdbc.queryForList(
                "select meal_id, item_order, food_id, food_name, grams, candidate_rank"
                        + " from meal_item where meal_id in "
                        + in(ids)
                        + " order by meal_id, item_order");
    }

    private static String in(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return "(-1)";
        }
        return ids.stream().map(String::valueOf).collect(Collectors.joining(",", "(", ")"));
    }

    private MealPhotoRecognition recognized(long memberId) {
        MealPhotoRecognition saved =
                recognitionRepository.save(
                        PhotoFixtures.separateFoods(
                                memberId,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                PhotoFixtures.model(),
                                List.of(PhotoFixtures.unlisted(1, "쌀밥"))));
        recognitionIds.add(saved.getId());
        return saved;
    }

    private Meal meal(long memberId, MealPhotoRecognition recognition, MealItem item) {
        Meal saved =
                mealRepository.saveAndFlush(
                        Meal.record(
                                UUID.randomUUID().toString(),
                                memberId,
                                1,
                                EATEN,
                                MealType.LUNCH,
                                List.of(item),
                                recognition == null ? null : MealPhotoReference.of(recognition),
                                EATEN.plusMinutes(30)));
        mealIds.add(saved.getId());
        return saved;
    }

    /** 검색으로 고른 음식 목록의 음식 항목. */
    private static MealItem searched() {
        return MealItem.ofFood(
                1L,
                "김치찌개",
                new NutritionPer100g(
                        new BigDecimal("50"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                new FoodAmount(300));
    }
}
