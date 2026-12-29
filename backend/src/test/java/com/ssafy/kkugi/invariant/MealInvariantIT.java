package com.ssafy.kkugi.invariant;

import com.ssafy.kkugi.domain.admin.application.CorrectionReviewCommandService;
import com.ssafy.kkugi.domain.admin.model.RejectReason;
import com.ssafy.kkugi.domain.admin.model.ReviewDecision;
import com.ssafy.kkugi.domain.meal.application.ChangedMeal;
import com.ssafy.kkugi.domain.meal.application.MealChangeCommand;
import com.ssafy.kkugi.domain.meal.application.MealCommandService;
import com.ssafy.kkugi.domain.meal.application.MealIdempotencyBegin;
import com.ssafy.kkugi.domain.meal.application.MealIdempotencyRequest;
import com.ssafy.kkugi.domain.meal.application.MealIdempotencyService;
import com.ssafy.kkugi.domain.meal.application.MealItemCommand;
import com.ssafy.kkugi.domain.meal.application.MealMutationService;
import com.ssafy.kkugi.domain.meal.application.MealSaveCommand;
import com.ssafy.kkugi.domain.meal.application.MemberFoodService;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.member.application.MemberWithdrawer;
import com.ssafy.kkugi.invariant.Interleaver.Op;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class MealInvariantIT extends World {
    @Autowired MealCommandService meals;
    @Autowired MealMutationService mutations;
    @Autowired MealIdempotencyService keys;
    @Autowired MemberFoodService foods;
    @Autowired MemberWithdrawer withdrawer;
    @Autowired CorrectionReviewCommandService reviews;

    private final OffsetDateTime eatenAt =
            today().atTime(0, 1)
                    .atZone(SEOUL)
                    .toOffsetDateTime()
                    .withOffsetSameInstant(ZoneOffset.UTC);
    private long meal;

    private MealSaveCommand save(String uuid, int revision, String food, Long photo) {
        return new MealSaveCommand(
                A,
                uuid,
                revision,
                eatenAt,
                MealType.LUNCH,
                photo,
                List.of(MealItemCommand.unlisted(food)));
    }

    private Action saving(String name, String uuid, int revision, String food, Long photo) {
        return act(name, () -> meals.save(save(uuid, revision, food, photo)));
    }

    private String uuid() {
        return UUID.randomUUID().toString();
    }

    private String savedMeal() {
        onboarded(A);
        String uuid = uuid();
        meals.save(save(uuid, 1, "밥", null));
        meal = jdbc.queryForObject("select id from meal", Long.class);
        drain();
        return uuid;
    }

    private MealChangeCommand change(String food, long version) {
        return new MealChangeCommand(
                A,
                meal,
                eatenAt,
                MealType.DINNER,
                List.of(MealItemCommand.unlisted(food)),
                version);
    }

    /** 컨트롤러와 같은 순서로 멱등 키를 쓴다. */
    private Action keyedChange(String name, String key, String food) {
        return new Action(
                name,
                () -> {
                    MealIdempotencyBegin<ChangedMeal> begun =
                            keys.beginChange(
                                    A,
                                    new MealIdempotencyRequest(
                                            key, MealIdempotencyService.fingerprint(food)));
                    if (begun.replayed()) {
                        return begun.replay();
                    }
                    try {
                        return mutations.change(change(food, 0), begun.lease());
                    } catch (RuntimeException e) {
                        keys.abort(A, begun.lease());
                        throw e;
                    }
                });
    }

    private Action keyedDelete(String name, String key) {
        return new Action(
                name,
                () -> {
                    MealIdempotencyBegin<Boolean> begun =
                            keys.beginDelete(
                                    A,
                                    new MealIdempotencyRequest(
                                            key, MealIdempotencyService.fingerprint("삭제")));
                    if (begun.replayed()) {
                        return begun.replay();
                    }
                    try {
                        mutations.delete(A, meal, 0, begun.lease());
                        return true;
                    } catch (RuntimeException e) {
                        keys.abort(A, begun.lease());
                        throw e;
                    }
                });
    }

    /** M6. 버전 0을 보고 고친 요청 가운데 성공은 하나이고, 저장된 버전은 1이다. */
    private Extra onlyOneApplied() {
        return (ops, sql) -> {
            List<String> broken = new ArrayList<>();
            long success = ops.stream().filter(op -> op.error == null).count();
            long version = jdbc.queryForObject("select version from meal", Long.class);
            if (success > 1 || version > 1) {
                broken.add("M6 성공 " + success + ", 버전 " + version);
            }
            return broken;
        };
    }

    /** M7. 같은 키의 성공 응답은 모두 같고, 성공으로 적힌 키가 있으면 쓰기는 딱 한 번 적용됐다. */
    private Extra keyAppliedOnce(boolean delete) {
        return (ops, sql) -> {
            List<String> broken = new ArrayList<>();
            List<Op> success = ops.stream().filter(op -> op.error == null).toList();
            long version = jdbc.queryForObject("select version from meal", Long.class);
            long recorded =
                    jdbc.queryForObject(
                            "select count(*) from meal_idempotency_key where status = 'SUCCEEDED'",
                            Long.class);
            if (version > 1 || recorded != version || (!success.isEmpty() && version != 1)) {
                broken.add("M7 버전 " + version + ", 성공 키 " + recorded + ", 성공 응답 " + success.size());
            }
            if (!delete
                    && success.stream()
                                    .map(op -> ((ChangedMeal) op.result).version())
                                    .distinct()
                                    .count()
                            > 1) {
                broken.add("M7 응답이 다르다");
            }
            return broken;
        };
    }

    @Test
    void saveTwice() {
        onboarded(A);
        String same = uuid();
        explore(
                "식사 저장 × 같은 저장",
                saving("저장", same, 1, "밥", null),
                saving("저장", same, 1, "밥", null));
        explore(
                "식사 저장 순번 1 × 순번 2",
                saving("순번1", same, 1, "밥", null),
                saving("순번2", same, 2, "국", null),
                (ops, sql) -> {
                    boolean second =
                            ops.stream().anyMatch(op -> op.error == null)
                                    && !jdbc.queryForList(
                                                    "select 1 from meal where client_revision = 2")
                                            .isEmpty();
                    String food =
                            jdbc.queryForList("select food_name from meal_item", String.class)
                                    .toString();
                    return second && !food.equals("[국]") ? List.of("M5 " + food) : List.of();
                });
        explore(
                "식사 저장 × 다른 식사 저장",
                saving("저장1", uuid(), 1, "밥", null),
                saving("저장2", uuid(), 1, "국", null));
    }

    @Test
    void saveAgainstExisting() {
        String uuid = savedMeal();
        explore(
                "있는 식사: 순번 2 저장 × 순번 3 저장",
                saving("순번2", uuid, 2, "국", null),
                saving("순번3", uuid, 3, "찌개", null));
        explore(
                "있는 식사: 순번 2 저장 × 삭제",
                saving("순번2", uuid, 2, "국", null),
                act("삭제", () -> mutations.delete(A, meal, 0)));
        explore(
                "있는 식사: 순번 2 저장 × 수정",
                saving("순번2", uuid, 2, "국", null),
                act("수정", () -> mutations.change(change("찌개", 0))));
    }

    @Test
    void changeTwice() {
        savedMeal();
        Action first = act("수정1", () -> mutations.change(change("국", 0)));
        Action second = act("수정2", () -> mutations.change(change("찌개", 0)));
        Action delete = act("삭제", () -> mutations.delete(A, meal, 0));
        explore("식사 수정 × 같은 버전의 수정", first, second, onlyOneApplied());
        explore("식사 수정 × 삭제", first, delete, onlyOneApplied());
        explore("식사 삭제 × 삭제", delete, delete);
    }

    @Test
    void idempotentChange() {
        savedMeal();
        explore(
                "멱등 키 수정 × 같은 키의 수정",
                keyedChange("수정", "k1", "국"),
                keyedChange("수정", "k1", "국"),
                keyAppliedOnce(false));
        explore(
                "멱등 키 수정 × 다른 키의 수정",
                keyedChange("수정1", "k1", "국"),
                keyedChange("수정2", "k2", "찌개"),
                onlyOneApplied());
    }

    @Test
    void idempotentDelete() {
        savedMeal();
        explore(
                "멱등 키 삭제 × 같은 키의 삭제",
                keyedDelete("삭제", "k1"),
                keyedDelete("삭제", "k1"),
                keyAppliedOnce(true));
        explore(
                "멱등 키 수정 × 멱등 키 삭제",
                keyedChange("수정", "k1", "국"),
                keyedDelete("삭제", "k2"),
                onlyOneApplied());
    }

    private Action photoMeal(String name) {
        String uuid = uuid();
        return act(
                name,
                () ->
                        meals.save(
                                new MealSaveCommand(
                                        A,
                                        uuid,
                                        1,
                                        eatenAt,
                                        MealType.LUNCH,
                                        1L,
                                        List.of(new MealItemCommand(1, 1, null, 200, "밥")))));
    }

    private void review(ReviewDecision decision) {
        reviews.review(
                1L, 99L, decision, decision == ReviewDecision.REJECTED ? RejectReason.OTHER : null);
    }

    @Test
    void photoMeal() throws Exception {
        onboarded(A);
        jdbc.update(
                "insert into meal_photo (id, format, size_bytes, object_key) values (1, 'JPEG', 10, 'k')");
        jdbc.update(
                "insert into meal_photo_recognition (id, member_id, photo_id, status, model_name,"
                        + " model_version) values (1, ?, 1, 'RECOGNIZED', 'm', '1')",
                A);
        jdbc.update(
                "insert into meal_photo_recognition_candidate (recognition_id, region_no, candidate_rank,"
                        + " model_food_code, confidence, food_name, grams, kcal_per_100g,"
                        + " carbohydrate_g_per_100g, protein_g_per_100g, fat_g_per_100g) values (1, 1, 1, 'c',"
                        + " 0.9, '밥', 200, 130, 28, 3, 1)");
        Action first = photoMeal("사진 식사1");
        Action second = photoMeal("사진 식사2");
        explore("사진 식사 저장 × 같은 사진의 다른 식사", first, second);
        explore("사진 식사 저장 × 검수", first, act("검수", () -> review(ReviewDecision.APPROVED)));
        explore("사진 식사 저장 × 탈퇴", first, act("탈퇴", () -> withdrawer.withdraw(A)));
        first.body().call();
        drain();
        explore(
                "검수 승인 × 검수 반려",
                act("승인", () -> review(ReviewDecision.APPROVED)),
                act("반려", () -> review(ReviewDecision.REJECTED)));
        explore(
                "검수 승인 × 탈퇴",
                act("승인", () -> review(ReviewDecision.APPROVED)),
                act("탈퇴", () -> withdrawer.withdraw(A)));
    }

    @Test
    void memberFood() {
        onboarded(A);
        UUID id = UUID.randomUUID();
        Action create = act("음식 등록", () -> food(id));
        explore("개인 음식 등록 × 같은 등록", create, create);
        long food =
                foods.create(
                                A,
                                id,
                                "내 음식",
                                100,
                                200,
                                BigDecimal.TEN,
                                BigDecimal.TEN,
                                BigDecimal.TEN)
                        .food()
                        .id();
        explore(
                "개인 음식으로 식사 저장 × 그 음식 숨기기",
                act(
                        "저장",
                        () ->
                                meals.save(
                                        new MealSaveCommand(
                                                A,
                                                "11111111-1111-4111-8111-111111111111",
                                                1,
                                                eatenAt,
                                                MealType.LUNCH,
                                                List.of(new MealItemCommand(food, 100, null))))),
                act("숨기기", () -> tx.executeWithoutResult(s -> foods.hide(A, food))));
        explore("개인 음식 등록 × 탈퇴", act("음식 등록", () -> food(UUID.randomUUID())), withdraw());
    }

    private void food(UUID id) {
        foods.create(A, id, "내 음식", 100, 200, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN);
    }

    private Action withdraw() {
        return act("탈퇴", () -> withdrawer.withdraw(A));
    }

    @Test
    void withdrawal() {
        savedMeal();
        explore("식사 저장 × 탈퇴", saving("저장", uuid(), 1, "밥", null), withdraw());
        explore("멱등 키 수정 × 탈퇴", keyedChange("수정", "k1", "국"), withdraw());
    }

    @Test
    void badges() {
        onboarded(A);
        // 단백질 500g 뱃지를 두 번째 식사가 채운다
        long food =
                jdbc.queryForObject(
                        "select id from food where protein_g_per_100g between 20 and 40 and is_active"
                                + " order by id limit 1",
                        Long.class);
        for (int i = 0; i < 2; i++) {
            meals.save(
                    new MealSaveCommand(
                            A,
                            uuid(),
                            1,
                            eatenAt,
                            MealType.LUNCH,
                            List.of(new MealItemCommand(food, 2000, null))));
        }
        keepPending = true;
        List<Long> events = pending();
        explore(
                "식사 뱃지 이벤트 × 같은 이벤트",
                act("뱃지", () -> pump.deliver(List.of(events.get(0)), 1)),
                act("뱃지", () -> pump.deliver(List.of(events.get(0)), 1)));
        explore(
                "식사 뱃지 이벤트 × 다음 식사의 이벤트",
                act("뱃지1", () -> pump.deliver(List.of(events.get(0)), 1)),
                act("뱃지2", () -> pump.deliver(List.of(events.get(1)), 1)));
        explore(
                "식사 뱃지 이벤트 × 식사 삭제",
                act("뱃지", () -> pump.deliver(List.of(events.get(0)), 1)),
                act(
                        "삭제",
                        () -> {
                            for (Long id : jdbc.queryForList("select id from meal", Long.class)) {
                                mutations.delete(A, id, 0);
                            }
                        }));
        explore(
                "식사 뱃지 이벤트 × 탈퇴",
                act("뱃지", () -> pump.deliver(List.of(events.get(0)), 1)),
                withdraw());
    }
}
