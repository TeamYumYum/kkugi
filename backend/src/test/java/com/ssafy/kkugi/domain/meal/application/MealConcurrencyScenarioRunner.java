package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.domain.meal.model.MealType;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 두 기기가 같은 식사를 고치거나 지우고, 잃어버린 응답을 같은 멱등 키로 다시 보내는 시나리오를 무작위로 돌린 뒤 불변조건을 확인한다. */
@Component
class MealConcurrencyScenarioRunner {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String[] NAMES = {"김밥", "라면", "만두", "쌀밥", "김치찌개"};

    private final MealCommandService commandService;
    private final MealMutationService mutationService;
    private final MealIdempotencyService idempotencyService;
    private final JdbcTemplate jdbc;

    MealConcurrencyScenarioRunner(
            MealCommandService commandService,
            MealMutationService mutationService,
            MealIdempotencyService idempotencyService,
            JdbcTemplate jdbc) {
        this.commandService = commandService;
        this.mutationService = mutationService;
        this.idempotencyService = idempotencyService;
        this.jdbc = jdbc;
    }

    void run(long memberId, int scenarios) {
        for (int scenario = 0; scenario < scenarios; scenario++) {
            runOne(memberId, new Random(scenario));
        }
    }

    private void runOne(long memberId, Random random) {
        String clientUuid = UUID.randomUUID().toString();
        OffsetDateTime eatenAt = todayNoon();
        long mealId =
                commandService
                        .save(
                                new MealSaveCommand(
                                        memberId,
                                        clientUuid,
                                        1,
                                        eatenAt,
                                        MealType.LUNCH,
                                        List.of(new MealItemCommand(null, null, "떡볶이"))))
                        .meal()
                        .id();
        try {
            Device[] devices = {new Device(), new Device()};
            State expected = read(mealId);
            int steps = 6 + random.nextInt(5);
            for (int step = 0; step < steps; step++) {
                Device device = devices[random.nextInt(devices.length)];
                int kind = random.nextInt(10);
                if (kind < 5) {
                    expected = patch(memberId, mealId, eatenAt, device, expected, random, false);
                } else if (kind < 8) {
                    expected = delete(memberId, mealId, device, expected, false);
                } else {
                    expected = retry(memberId, mealId, eatenAt, device, expected, random);
                }
                check(mealId, clientUuid, memberId, expected);
            }
        } finally {
            jdbc.update("delete from meal_item where meal_id = ?", mealId);
            jdbc.update("delete from meal where id = ?", mealId);
            jdbc.update("delete from meal_idempotency_key where member_id = ?", memberId);
        }
    }

    private State patch(
            long memberId,
            long mealId,
            OffsetDateTime eatenAt,
            Device device,
            State expected,
            Random random,
            boolean retry) {
        String name = retry ? device.lastName : NAMES[random.nextInt(NAMES.length)];
        String key = retry ? device.lastKey : UUID.randomUUID().toString();
        long seen = retry ? device.lastExpected : expected.version;
        MealType type =
                retry ? device.lastType : (random.nextBoolean() ? MealType.SNACK : MealType.DINNER);
        MealChangeCommand command =
                new MealChangeCommand(
                        memberId,
                        mealId,
                        eatenAt,
                        type,
                        List.of(new MealItemCommand(null, null, name)),
                        seen);
        MealIdempotencyRequest idempotency =
                new MealIdempotencyRequest(
                        key,
                        MealIdempotencyService.fingerprint(
                                "PATCH", Long.toString(mealId), Long.toString(seen), name + type));
        device.lastKey = key;
        device.lastExpected = seen;
        device.lastType = type;
        device.lastName = name;
        device.lastWasDelete = false;
        Optional<ChangedMeal> replayed = idempotencyService.beginChange(memberId, idempotency);
        if (replayed.isPresent()) {
            State current = read(mealId);
            assertThat(current.version).isEqualTo(expected.version);
            assertThat(current.deleted).isEqualTo(expected.deleted);
            assertThat(current.foodName).isEqualTo(expected.foodName);
            return expected;
        }
        try {
            ChangedMeal changed = mutationService.change(command, idempotency);
            device.seenVersion = changed.version();
            return new State(changed.version(), false, changed.items().getFirst().getFoodName());
        } catch (MealVersionConflictException | MealException | MealIdempotencyException e) {
            idempotencyService.abort(memberId, idempotency);
            return expected;
        }
    }

    private State delete(long memberId, long mealId, Device device, State expected, boolean retry) {
        String key = retry ? device.lastKey : UUID.randomUUID().toString();
        long seen = retry ? device.lastExpected : expected.version;
        MealIdempotencyRequest idempotency =
                new MealIdempotencyRequest(
                        key,
                        MealIdempotencyService.fingerprint(
                                "DELETE", Long.toString(mealId), Long.toString(seen), ""));
        device.lastKey = key;
        device.lastExpected = seen;
        device.lastWasDelete = true;
        if (idempotencyService.beginDelete(memberId, idempotency)) {
            State current = read(mealId);
            assertThat(current.version).isEqualTo(expected.version);
            assertThat(current.deleted).isEqualTo(expected.deleted);
            return expected;
        }
        try {
            mutationService.delete(memberId, mealId, seen, idempotency);
            State current = read(mealId);
            assertThat(current.deleted).isTrue();
            device.seenVersion = current.version;
            return current;
        } catch (MealVersionConflictException | MealException | MealIdempotencyException e) {
            idempotencyService.abort(memberId, idempotency);
            return expected;
        }
    }

    private State retry(
            long memberId,
            long mealId,
            OffsetDateTime eatenAt,
            Device device,
            State expected,
            Random random) {
        if (device.lastKey == null) {
            return patch(memberId, mealId, eatenAt, device, expected, random, false);
        }
        if (device.lastWasDelete) {
            return delete(memberId, mealId, device, expected, true);
        }
        return patch(memberId, mealId, eatenAt, device, expected, random, true);
    }

    private void check(long mealId, String clientUuid, long memberId, State expected) {
        State current = read(mealId);
        assertThat(current.deleted).isEqualTo(expected.deleted);
        assertThat(current.version).isEqualTo(expected.version);
        assertThat(current.foodName).isEqualTo(expected.foodName);
        Integer active =
                jdbc.queryForObject(
                        "select count(*) from meal where client_uuid = ? and deleted_at is null",
                        Integer.class,
                        clientUuid);
        assertThat(active).isLessThanOrEqualTo(1);
        if (current.deleted) {
            assertThat(current.foodName).isNotNull();
        }
    }

    private State read(long mealId) {
        Long version =
                jdbc.queryForObject("select version from meal where id = ?", Long.class, mealId);
        Integer deleted =
                jdbc.queryForObject(
                        "select count(*) from meal where id = ? and deleted_at is not null",
                        Integer.class,
                        mealId);
        String name =
                jdbc.queryForObject(
                        "select food_name from meal_item where meal_id = ? order by item_order limit 1",
                        String.class,
                        mealId);
        return new State(version, deleted == 1, name);
    }

    private static OffsetDateTime todayNoon() {
        return LocalDateTime.now(SEOUL)
                .toLocalDate()
                .atStartOfDay()
                .atOffset(ZoneOffset.ofHours(9));
    }

    private static final class Device {
        long seenVersion;
        String lastKey;
        long lastExpected;
        MealType lastType;
        String lastName;
        boolean lastWasDelete;
    }

    private record State(long version, boolean deleted, String foodName) {}
}
