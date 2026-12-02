package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.event.FirstRecordBadgeAwarded;
import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.MemberBadge;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.member.application.MemberNotifications;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 식사 기록부터 보상 내역까지를 대조하고 빠진 것을 채운다(S15P31E101-804).
 *
 * <p>기록 뒤 지급은 발행 기록 장치(ADR-0035)가 최소 한 번 전달한다. 그래도 다음 경우에는 지급이나 알림이 빠진 채 남는다.
 *
 * <ul>
 *   <li>같은 발행 기록을 전달하는 도중 서버가 다섯 번 꺼지면 그 줄은 결과를 모르는 다섯 번째 시도로 보고 멈춘다. 멈춘 줄은 사람이 SQL로 되살릴 때까지 전달되지
 *       않는다.
 *   <li>핸들러가 다섯 번 모두 실패해도 멈춘다.
 *   <li>마일스톤 뱃지 알림처럼 아직 커밋 뒤 콜백으로 남기는 알림은 커밋 직후 서버가 꺼지면 사라진다.
 * </ul>
 *
 * <p>이 대사는 이벤트를 다시 보내지 않고, 지금 DB 상태를 기준으로 결과를 맞춘다. {@code [from, to)}에 식사를 처음 저장한 회원마다 다음을 한다.
 *
 * <ol>
 *   <li>지금 조건을 채웠는데 받지 않은 뱃지({@link BadgeAwarder#eligible})를 같은 지급 경로({@link BadgeAwarder#award})로
 *       준다. 지급은 {@code member_badge} 유일 제약으로 멱등이므로, 막 지급되는 중인 뱃지와 겹쳐도 한 번만 남는다.
 *   <li>{@code [from, to)}에 받은 뱃지 가운데 알림함에 알림({@code BADGE:<뱃지 ID>})이 없는 것을 한 번 남긴다. 알림함 저장도 유일 제약과
 *       회원 잠금으로 멱등이다.
 * </ol>
 *
 * <p>정상 경로의 재시도가 끝난 범위만 보도록 부르는 쪽이 {@code to}를 충분히 과거로 둔다({@link RecordRewardReconcileScheduler}).
 * 채운 건은 경고 로그와 지표 {@value #REPAIRED_METRIC}(태그 {@code kind}=grant·notification)로 남긴다. 0이 아니면 정상 경로
 * 어딘가가 빠뜨렸다는 뜻이다.
 *
 * <p>{@link BadgeAwarder#award}는 바깥 트랜잭션이 있으면 예외를 던지므로 여기에 {@code @Transactional}을 두지 않는다. 한 회원이
 * 실패해도 다음 회원을 계속 본다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecordRewardReconciler {

    static final String REPAIRED_METRIC = "kkugi.growth.reward.reconcile.repaired";

    private final MealQueryService meals;
    private final BadgeAwarder badgeAwarder;
    private final BadgeAwardStore store;
    private final MemberNotifications notifications;
    private final MeterRegistry meterRegistry;

    /**
     * @param from 식사 저장 시각과 뱃지 획득 시각의 시작(포함, 한국 시간)
     * @param to 끝(제외, 한국 시간)
     */
    public Result reconcile(LocalDateTime from, LocalDateTime to) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("보상 대사는 바깥 트랜잭션 없이 불러야 한다.");
        }
        List<Long> members = meals.memberIdsRecordedBetween(from, to);
        long missingGrants = 0;
        long repairedGrants = 0;
        long missingNotifications = 0;
        long failedMembers = 0;
        for (Long memberId : members) {
            try {
                Set<String> justAwarded = new HashSet<>();
                List<Badge> missing = badgeAwarder.eligible(memberId);
                if (!missing.isEmpty()) {
                    missingGrants += missing.size();
                    log.warn(
                            "기록 보상이 빠져 다시 지급한다. memberId={}, badges={}",
                            memberId,
                            missing.stream().map(Badge::getCode).toList());
                    for (GrowthBadge awarded : badgeAwarder.award(memberId, missing)) {
                        repairedGrants++;
                        justAwarded.add(awarded.code());
                    }
                }
                missingNotifications += fillNotifications(memberId, from, to, justAwarded);
            } catch (RuntimeException e) {
                failedMembers++;
                log.error("보상 대사가 이 회원에서 실패했다. 다음 대사 때 다시 본다. memberId={}", memberId, e);
            }
        }
        meterRegistry.counter(REPAIRED_METRIC, "kind", "grant").increment(repairedGrants);
        meterRegistry
                .counter(REPAIRED_METRIC, "kind", "notification")
                .increment(missingNotifications);
        Result result =
                new Result(
                        members.size(),
                        missingGrants,
                        repairedGrants,
                        missingNotifications,
                        failedMembers);
        if (missingGrants > 0 || missingNotifications > 0 || failedMembers > 0) {
            log.warn("보상 대사 결과. from={}, to={}, result={}", from, to, result);
        } else {
            log.info("보상 대사 결과. from={}, to={}, result={}", from, to, result);
        }
        return result;
    }

    /** 이번 대사가 막 지급한 뱃지는 지급 트랜잭션의 발행 기록이 알림을 남기므로 건너뛴다. */
    private long fillNotifications(
            Long memberId, LocalDateTime from, LocalDateTime to, Set<String> justAwarded) {
        Map<String, Badge> byKey = new LinkedHashMap<>();
        for (MemberBadge earned : store.earnedBetween(memberId, from, to)) {
            Badge badge = earned.getBadge();
            if (!justAwarded.contains(badge.getCode())) {
                byKey.put(FirstRecordBadgeAwarded.notificationKey(badge.getId()), badge);
            }
        }
        Set<String> present = notifications.existingKeys(memberId, byKey.keySet());
        long filled = 0;
        for (Map.Entry<String, Badge> entry : byKey.entrySet()) {
            if (present.contains(entry.getKey())) {
                continue;
            }
            Badge badge = entry.getValue();
            log.warn("뱃지 알림이 빠져 알림함에 남긴다. memberId={}, badge={}", memberId, badge.getCode());
            notifications.recordOnce(
                    memberId,
                    entry.getKey(),
                    FirstRecordBadgeAwarded.NOTIFICATION_TITLE,
                    badge.getName(),
                    FirstRecordBadgeAwarded.notificationData(badge.getId()));
            filled++;
        }
        return filled;
    }

    /**
     * @param members 대조한 회원 수
     * @param missingGrants 조건을 채웠는데 받지 않았던 뱃지 수
     * @param repairedGrants 그 가운데 이번 대사가 지급한 수. 다른 경로가 먼저 지급했으면 빠진다
     * @param missingNotifications 알림함에 없어 이번 대사가 남긴 뱃지 알림 수
     * @param failedMembers 대사 도중 예외가 난 회원 수
     */
    public record Result(
            int members,
            long missingGrants,
            long repairedGrants,
            long missingNotifications,
            long failedMembers) {}
}
