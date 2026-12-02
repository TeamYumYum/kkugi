package com.ssafy.kkugi.crash;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 성공 응답을 받은 식사 ID를 원본(식사)부터 발행 기록, 처리됨 표시, 보상 내역(뱃지 획득, 알림함)까지 SQL로 대조한다. 서버의 지급 코드를 쓰지 않고 테이블만
 * 읽는다. 기대 뱃지는 하네스가 보낸 음식(100g당 단백질 25g)의 저장된 영양값으로 직접 계산한다.
 */
final class RewardLedger {

    static final String ON_MEAL_RECORDED = "growth.badge-award-on-meal-recorded";

    private RewardLedger() {}

    /** 회원 범위 [fromMember, toMember)의 대조 결과. */
    static Report reconcile(
            JdbcTemplate jdbc, Collection<Ack> acks, long fromMember, long toMember) {
        Set<Long> mealsInDb =
                new HashSet<>(
                        jdbc.queryForList(
                                "select id from meal where member_id >= ? and member_id < ?"
                                        + " and deleted_at is null",
                                Long.class,
                                fromMember,
                                toMember));
        Map<Long, Outbox> outbox = new HashMap<>();
        jdbc.query(
                "select cast(json_unquote(json_extract(payload, '$.mealId')) as unsigned) meal_id,"
                        + " processed_at is not null processed, next_attempt_at is null stopped"
                        + " from event_publication where handler_id = ?",
                rs -> {
                    long mealId = rs.getLong("meal_id");
                    Outbox row = new Outbox(rs.getBoolean("processed"), rs.getBoolean("stopped"));
                    outbox.merge(
                            mealId,
                            row,
                            (a, b) ->
                                    new Outbox(a.processed || b.processed, a.stopped && b.stopped));
                },
                ON_MEAL_RECORDED);
        Map<Long, String> codes = new HashMap<>();
        jdbc.query(
                "select id, code from badge",
                rs -> {
                    codes.put(rs.getLong("id"), rs.getString("code"));
                });
        Map<Long, Integer> thresholds = new HashMap<>();
        jdbc.query(
                "select id, threshold from badge where category = 'DIET' and condition_kind = 'PROTEIN_G'",
                rs -> {
                    thresholds.put(rs.getLong("id"), rs.getInt("threshold"));
                });
        long firstDiet =
                jdbc.queryForObject(
                        "select id from badge where code = 'DIET_FIRST_RECORD'", Long.class);
        Map<Long, Set<Long>> expected = new HashMap<>();
        jdbc.query(
                "select m.member_id, sum(mi.grams * mi.protein_g_per_100g) / 100 protein"
                        + " from meal m join meal_item mi on mi.meal_id = m.id"
                        + " where m.member_id >= ? and m.member_id < ? and m.deleted_at is null"
                        + " group by m.member_id",
                rs -> {
                    BigDecimal protein = rs.getBigDecimal("protein");
                    Set<Long> badges = new HashSet<>();
                    badges.add(firstDiet);
                    thresholds.forEach(
                            (badgeId, threshold) -> {
                                if (protein.compareTo(BigDecimal.valueOf(threshold)) >= 0) {
                                    badges.add(badgeId);
                                }
                            });
                    expected.put(rs.getLong("member_id"), badges);
                },
                fromMember,
                toMember);
        Map<Long, Set<Long>> earned = new HashMap<>();
        jdbc.query(
                "select member_id, badge_id from member_badge where member_id >= ? and member_id < ?",
                rs -> {
                    earned.computeIfAbsent(rs.getLong("member_id"), id -> new HashSet<>())
                            .add(rs.getLong("badge_id"));
                },
                fromMember,
                toMember);
        long duplicateGrants =
                jdbc.queryForObject(
                        "select count(*) from (select member_id, badge_id from member_badge"
                                + " where member_id >= ? and member_id < ?"
                                + " group by member_id, badge_id having count(*) > 1) d",
                        Long.class,
                        fromMember,
                        toMember);
        long duplicateNotifications =
                jdbc.queryForObject(
                        "select count(*) from (select member_id, notification_key from"
                                + " member_notification where member_id >= ? and member_id < ?"
                                + " group by member_id, notification_key having count(*) > 1) d",
                        Long.class,
                        fromMember,
                        toMember);
        Set<String> notified = new HashSet<>();
        jdbc.query(
                "select member_id, notification_key from member_notification"
                        + " where member_id >= ? and member_id < ?",
                rs -> {
                    notified.add(rs.getLong("member_id") + "|" + rs.getString("notification_key"));
                },
                fromMember,
                toMember);

        long missingGrants = 0;
        long unexpectedGrants = 0;
        long missingNotifications = 0;
        long grants = 0;
        Set<Long> membersWithGap = new HashSet<>();
        Map<String, Long> gapsByBadge = new java.util.TreeMap<>();
        for (Map.Entry<Long, Set<Long>> entry : expected.entrySet()) {
            Set<Long> got = earned.getOrDefault(entry.getKey(), Set.of());
            for (Long badge : entry.getValue()) {
                if (!got.contains(badge)) {
                    missingGrants++;
                    gapsByBadge.merge("grant:" + codes.get(badge), 1L, Long::sum);
                    membersWithGap.add(entry.getKey());
                }
            }
        }
        for (Map.Entry<Long, Set<Long>> entry : earned.entrySet()) {
            Set<Long> want = expected.getOrDefault(entry.getKey(), Set.of());
            for (Long badge : entry.getValue()) {
                grants++;
                if (!want.contains(badge)) {
                    unexpectedGrants++;
                }
                if (!notified.contains(entry.getKey() + "|BADGE:" + badge)) {
                    missingNotifications++;
                    gapsByBadge.merge("notification:" + codes.get(badge), 1L, Long::sum);
                    membersWithGap.add(entry.getKey());
                }
            }
        }

        long missingSource = 0;
        long missingOutbox = 0;
        long unprocessed = 0;
        long stopped = 0;
        long missingProcessing = 0;
        Set<Long> ackedIds = new HashSet<>();
        for (Ack ack : acks) {
            ackedIds.add(ack.mealId());
            boolean gap = false;
            if (!mealsInDb.contains(ack.mealId())) {
                missingSource++;
                gap = true;
            }
            Outbox row = outbox.get(ack.mealId());
            if (row == null) {
                missingOutbox++;
                gap = true;
            } else if (!row.processed) {
                unprocessed++;
                if (row.stopped) {
                    stopped++;
                }
            }
            if (membersWithGap.contains(ack.memberId())) {
                gap = true;
            }
            if (gap) {
                missingProcessing++;
            }
        }
        long committedNotAcked = mealsInDb.stream().filter(id -> !ackedIds.contains(id)).count();
        return new Report(
                acks.size(),
                mealsInDb.size(),
                committedNotAcked,
                expected.size(),
                grants,
                missingSource,
                missingOutbox,
                unprocessed,
                stopped,
                missingGrants,
                unexpectedGrants,
                missingNotifications,
                duplicateGrants,
                duplicateNotifications,
                missingProcessing,
                List.copyOf(new ArrayList<>(membersWithGap)),
                Map.copyOf(gapsByBadge));
    }

    record Ack(long mealId, long memberId) {}

    private record Outbox(boolean processed, boolean stopped) {}

    record Report(
            long ackedMeals,
            long mealsInDb,
            long committedNotAcked,
            long members,
            long grants,
            long missingSource,
            long missingOutbox,
            long outboxUnprocessed,
            long outboxStopped,
            long missingGrants,
            long unexpectedGrants,
            long missingNotifications,
            long duplicateGrants,
            long duplicateNotifications,
            long missingProcessing,
            List<Long> membersWithGap,
            Map<String, Long> gapsByBadge) {

        /** 챌린지의 두 불변조건. 누락된 처리 0건, 같은 자격으로 두 번 지급된 뱃지 0건. */
        boolean clean() {
            return missingProcessing == 0
                    && unexpectedGrants == 0
                    && duplicateGrants == 0
                    && duplicateNotifications == 0;
        }

        String line(String label) {
            return ("LEDGER %s ackedMeals=%d mealsInDb=%d committedNotAcked=%d members=%d grants=%d"
                            + " missingSource=%d missingOutbox=%d outboxUnprocessed=%d outboxStopped=%d"
                            + " missingGrants=%d unexpectedGrants=%d missingNotifications=%d"
                            + " duplicateGrants=%d duplicateNotifications=%d missingProcessing=%d"
                            + " gapMembers=%d gapsByBadge=%s")
                    .formatted(
                            label,
                            ackedMeals,
                            mealsInDb,
                            committedNotAcked,
                            members,
                            grants,
                            missingSource,
                            missingOutbox,
                            outboxUnprocessed,
                            outboxStopped,
                            missingGrants,
                            unexpectedGrants,
                            missingNotifications,
                            duplicateGrants,
                            duplicateNotifications,
                            missingProcessing,
                            membersWithGap.size(),
                            new java.util.TreeMap<>(gapsByBadge).toString().replace(" ", ""));
        }
    }
}
