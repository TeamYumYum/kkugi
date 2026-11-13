package com.ssafy.kkugi.domain.meal.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;

import com.ssafy.kkugi.domain.meal.application.MealWithdrawalWriter;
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
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-283 T1~T8. 테스트를 트랜잭션으로 감싸지 않아 탈퇴 커밋 뒤 핸들러가 실제로 돈다(ADR-0008 AFTER_COMMIT, H2).
// 다른 테스트가 남긴 행과 섞이지 않게 이 테스트만 쓰는 회원 ID를 쓰고, 만든 행은 ID로 지운다(회원 ID가 지워지므로).
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class MealWithdrawalHandlerTest {

    private static final long A = 9_283_101L;
    private static final long B = 9_283_102L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 12, 30);
    private static final LocalDateTime NOON = NOW.withMinute(0);

    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MealPhotoRecognitionRepository recognitionRepository;
    @MockitoSpyBean private MealRepository mealRepository;
    @MockitoSpyBean private MealWithdrawalWriter writer;

    private final List<Long> mealIds = new ArrayList<>();
    private final List<Long> recognitionIds = new ArrayList<>();

    /** A의 사진 인식: 식사로 이어진 성공, 식사로 이어지지 않은 성공, 인식 실패(사진 식사로 이어짐). 지운 사진 식사용 성공 하나 더. */
    private long recognizedWithMeal;

    private long recognizedWithoutMeal;
    private long failed;
    private long recognizedForDeletedMeal;

    /** A의 사진 식사 셋과 사진 없는 식사 셋 */
    private long photoMeal;

    private long deletedPhotoMeal;
    private long failedPhotoMeal;
    private long searchMeal;
    private long directMeal;
    private long deletedSearchMeal;

    /** B의 데이터 */
    private long otherRecognition;

    private long otherPhotoMeal;
    private long otherSearchMeal;

    @BeforeEach
    void seed() {
        inTransaction(
                () -> {
                    MealPhotoRecognition r1 = recognized(A);
                    MealPhotoRecognition r2 = recognized(A);
                    MealPhotoRecognition r3 =
                            save(
                                    MealPhotoRecognition.failed(
                                            A,
                                            MealPhoto.of(PhotoFixtures.jpeg()),
                                            RecognitionFailure.TIMEOUT));
                    MealPhotoRecognition r4 = recognized(A);
                    recognizedWithMeal = r1.getId();
                    recognizedWithoutMeal = r2.getId();
                    failed = r3.getId();
                    recognizedForDeletedMeal = r4.getId();

                    photoMeal = meal(A, r1, MealItem.unlisted("쌀밥").fromCandidate(1, 1)).getId();
                    Meal deletedPhoto = meal(A, r4, MealItem.unlisted("김밥").fromCandidate(1, 1));
                    deletedPhoto.delete(NOW);
                    deletedPhotoMeal = deletedPhoto.getId();
                    failedPhotoMeal = meal(A, r3, searched()).getId();
                    searchMeal = meal(A, null, searched()).getId();
                    directMeal = meal(A, null, MealItem.unlisted("할머니 손만두")).getId();
                    Meal deletedSearch = meal(A, null, searched());
                    deletedSearch.delete(NOW);
                    deletedSearchMeal = deletedSearch.getId();

                    MealPhotoRecognition rb = recognized(B);
                    otherRecognition = rb.getId();
                    otherPhotoMeal =
                            meal(B, rb, MealItem.unlisted("쌀밥").fromCandidate(1, 1)).getId();
                    otherSearchMeal = meal(B, null, searched()).getId();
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
    }

    // T1
    @Test
    void 사진_인식은_회원_ID만_지우고_사진과_후보는_남는다() {
        List<Long> aRecognitions =
                List.of(
                        recognizedWithMeal,
                        recognizedWithoutMeal,
                        failed,
                        recognizedForDeletedMeal);
        List<Map<String, Object>> before = recognitionRows(aRecognitions);

        withdrawAndCommit(A);

        List<Map<String, Object>> after = recognitionRows(aRecognitions);
        assertThat(after).extracting(row -> row.get("member_id")).containsOnlyNulls();
        assertThat(withoutMemberId(after)).isEqualTo(withoutMemberId(before));
        // 비교가 비어 있지 않음을 확인한다. 성공한 인식은 후보와 모델 단계가 있고, 실패한 인식은 둘 다 없다
        assertThat(before)
                .extracting(row -> ((List<?>) row.get("candidates")).size())
                .containsExactly(1, 1, 0, 1);
        assertThat(before)
                .extracting(row -> row.get("model_stage"))
                .containsExactly("Production", "Production", null, "Production");
        assertThat(after)
                .extracting(row -> row.get("status"))
                .containsExactly("RECOGNIZED", "RECOGNIZED", "FAILED", "RECOGNIZED");
    }

    // T2
    @Test
    void 사진_식사는_회원_ID만_지우고_항목과_삭제표식은_남는다() {
        List<Long> photoMeals = List.of(photoMeal, deletedPhotoMeal, failedPhotoMeal);
        List<Map<String, Object>> before = mealRows(photoMeals);
        List<Map<String, Object>> itemsBefore = itemRows(photoMeals);

        withdrawAndCommit(A);

        List<Map<String, Object>> after = mealRows(photoMeals);
        assertThat(after).extracting(row -> row.get("member_id")).containsOnlyNulls();
        for (int i = 0; i < after.size(); i++) {
            Map<String, Object> was = before.get(i);
            Map<String, Object> now = after.get(i);
            assertThat(now.get("deleted_at")).isEqualTo(was.get("deleted_at"));
            assertThat(now.get("eaten_at")).isEqualTo(was.get("eaten_at"));
            assertThat(now.get("client_uuid")).isEqualTo(was.get("client_uuid"));
            assertThat(now.get("photo_recognition_id")).isEqualTo(was.get("photo_recognition_id"));
            assertThat(((Number) now.get("version")).longValue())
                    .isEqualTo(((Number) was.get("version")).longValue() + 1);
        }
        assertThat(after.get(1).get("deleted_at")).isNotNull();
        assertThat(itemRows(photoMeals)).isEqualTo(itemsBefore);
    }

    // T3
    @Test
    void 사진_없는_식사와_항목은_지운다() {
        List<Long> withoutPhoto = List.of(searchMeal, directMeal, deletedSearchMeal);
        assertThat(itemRows(withoutPhoto)).hasSize(3);

        withdrawAndCommit(A);

        assertThat(mealRows(withoutPhoto)).isEmpty();
        assertThat(itemRows(withoutPhoto)).isEmpty();
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from meal where member_id = ?", Long.class, A))
                .isZero();
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from meal where member_id is null and"
                                        + " photo_recognition_id is null",
                                Long.class))
                .isZero();
    }

    // T4
    @Test
    void 다른_회원의_식사와_사진_인식은_그대로다() {
        List<Long> otherMeals = List.of(otherPhotoMeal, otherSearchMeal);
        List<Map<String, Object>> mealsBefore = mealRows(otherMeals);
        List<Map<String, Object>> itemsBefore = itemRows(otherMeals);
        List<Map<String, Object>> recognitionBefore = recognitionRows(List.of(otherRecognition));

        withdrawAndCommit(A);

        assertThat(mealRows(otherMeals)).isEqualTo(mealsBefore);
        assertThat(itemRows(otherMeals)).isEqualTo(itemsBefore);
        assertThat(recognitionRows(List.of(otherRecognition))).isEqualTo(recognitionBefore);
        assertThat(mealsBefore)
                .extracting(row -> ((Number) row.get("member_id")).longValue())
                .containsOnly(B);
    }

    // T5
    @Test
    void 같은_이벤트를_두번_받아도_결과가_같다(CapturedOutput output) {
        withdrawAndCommit(A);
        Snapshot first = snapshot();

        assertThatCode(() -> withdrawAndCommit(A)).doesNotThrowAnyException();

        assertThat(snapshot()).isEqualTo(first);
        assertThat(output).doesNotContain("탈퇴 뒤 식사 데이터 정리에 실패했다");
    }

    // T6
    @Test
    void 롤백된_트랜잭션의_이벤트는_처리하지_않는다() {
        Snapshot before = snapshot();

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            eventPublisher.publishEvent(new MemberWithdrawn(A));
                            status.setRollbackOnly();
                        });

        assertThat(snapshot()).isEqualTo(before);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from meal where member_id = ?", Long.class, A))
                .isEqualTo(6);
    }

    // T7
    @Test
    void 처리에_실패하면_회원_ID와_함께_로그만_남기고_던지지_않는다(CapturedOutput output) {
        doThrow(new IllegalStateException("정리 실패")).when(writer).forget(anyLong());
        Snapshot before = snapshot();

        assertThatCode(() -> withdrawAndCommit(A)).doesNotThrowAnyException();

        assertThat(output).contains("탈퇴 뒤 식사 데이터 정리에 실패했다").contains("memberId=" + A);
        assertThat(snapshot()).isEqualTo(before);
    }

    // T8
    @Test
    void 중간에_실패하면_아무것도_바뀌지_않는다(CapturedOutput output) {
        doThrow(new IllegalStateException("삭제 실패"))
                .when(mealRepository)
                .deleteMealsWithoutPhoto(anyLong());
        Snapshot before = snapshot();

        assertThatCode(() -> withdrawAndCommit(A)).doesNotThrowAnyException();

        assertThat(snapshot()).isEqualTo(before);
        assertThat(recognitionRows(List.of(recognizedWithMeal)))
                .extracting(row -> ((Number) row.get("member_id")).longValue())
                .containsExactly(A);
        assertThat(output).contains("memberId=" + A);
    }

    /** Member의 탈퇴 유스케이스처럼 트랜잭션 안에서 탈퇴 사실을 발행하고 커밋한다. */
    private void withdrawAndCommit(long memberId) {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> eventPublisher.publishEvent(new MemberWithdrawn(memberId)));
    }

    private record Snapshot(
            List<Map<String, Object>> meals,
            List<Map<String, Object>> items,
            List<Map<String, Object>> recognitions) {}

    private Snapshot snapshot() {
        return new Snapshot(mealRows(mealIds), itemRows(mealIds), recognitionRows(recognitionIds));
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

    /** 사진 인식의 칸과 사진 객체 키, 후보 수. 순서는 넘긴 ID 순서다. */
    private List<Map<String, Object>> recognitionRows(List<Long> ids) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (long id : ids) {
            rows.add(
                    jdbc.queryForMap(
                            "select r.id, r.member_id, r.photo_id, r.status, r.failure_reason,"
                                    + " r.model_name, r.model_version, r.model_stage, r.created_at,"
                                    + " p.object_key, p.format, p.size_bytes, p.created_at as photo_created_at"
                                    + " from meal_photo_recognition r join meal_photo p"
                                    + " on p.id = r.photo_id where r.id = ?",
                            id));
            // 후보는 칸 전체를 순위 차례로 비교한다(플랜 T1 "후보 수와 값")
            rows.getLast()
                    .put(
                            "candidates",
                            jdbc.queryForList(
                                    "select candidate_rank, model_food_code, confidence, food_id,"
                                            + " food_name, grams, kcal_per_100g,"
                                            + " carbohydrate_g_per_100g, protein_g_per_100g,"
                                            + " fat_g_per_100g"
                                            + " from meal_photo_recognition_candidate"
                                            + " where recognition_id = ? order by candidate_rank",
                                    id));
        }
        // 바이트 배열은 내용으로 비교하도록 리스트로 바꾼다
        rows.forEach(
                row ->
                        row.replaceAll(
                                (key, value) ->
                                        value instanceof byte[] bytes ? toList(bytes) : value));
        return rows;
    }

    private static List<Map<String, Object>> withoutMemberId(List<Map<String, Object>> rows) {
        return rows.stream()
                .map(
                        row -> {
                            Map<String, Object> copy = new LinkedHashMap<>(row);
                            copy.remove("member_id");
                            return copy;
                        })
                .toList();
    }

    private static List<Byte> toList(byte[] bytes) {
        List<Byte> list = new ArrayList<>(bytes.length);
        for (byte b : bytes) {
            list.add(b);
        }
        return list;
    }

    private static String in(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return "(-1)";
        }
        return ids.stream().map(String::valueOf).collect(Collectors.joining(",", "(", ")"));
    }

    private MealPhotoRecognition recognized(long memberId) {
        return save(
                PhotoFixtures.separateFoods(
                        memberId,
                        MealPhoto.of(PhotoFixtures.jpeg()),
                        PhotoFixtures.model(),
                        List.of(PhotoFixtures.unlisted(1, "쌀밥"))));
    }

    private MealPhotoRecognition save(MealPhotoRecognition recognition) {
        MealPhotoRecognition saved = recognitionRepository.save(recognition);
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
                                NOON,
                                MealType.LUNCH,
                                List.of(item),
                                recognition == null ? null : MealPhotoReference.of(recognition),
                                NOW));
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

    private void inTransaction(Runnable work) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> work.run());
    }
}
