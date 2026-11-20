package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 아직 기존 회원에게 확인하지 않은 뱃지 정의를 찾아, 성장 기록이 있는 회원에게 지급한다(S15P31E101-790 플랜 D12, REQ-GROWTH-08).
 *
 * <p>성장 조회는 더 이상 지급하지 않는다(플랜 D3). 그래서 시드에 새 정의가 생기면 이미 조건을 넘은 회원에게 줄 경로가 이 처리뿐이다. 정의의 {@code
 * backfilled_at}이 비어 있으면 아직 확인하지 않은 것이고, 실패 없이 끝나면 그 시각을 채운다.
 *
 * <p>회원을 확인하는 정의는 조건을 다시 계산할 수 있는 첫 기록({@code FIRST_RECORD})과 누적({@code VOLUME_KG}, {@code
 * PROTEIN_G})뿐이다. 연속 달성({@code STREAK_DAYS}, {@code STREAK_WEEKS})은 판정 이벤트가 지급하므로 회원을 확인하지 않고 시각만
 * 채운다.
 *
 * <p>회원마다 {@link BadgeAwarder#eligible}로 지금 조건을 채운 뱃지를 구하고, 이번에 확인할 정의로 거른 뒤 {@link
 * BadgeAwarder#award}로 지급한다. 첫 기록은 Meal·Workout 공개 조회로, 누적은 합계 조회로 확인하므로 다른 도메인의 테이블을 직접 읽지 않는다. 이미
 * 받은 뱃지는 미지급 조회에서 빠지므로 다시 돌아도 중복 지급이 없다. {@link RecordBadgeAwardService#awardAfterRecord}는 "방금 기록을
 * 저장했다"는 전제로 첫 기록 뱃지를 조건 확인 없이 주므로 여기서 쓰지 않는다.
 *
 * <p><b>한계.</b> {@code eligible}의 첫 기록 확인은 성장 시작일부터 오늘까지만 보고, 그 기간도 최근 365일로 제한한다. 그보다 오래된 기록만 있는
 * 회원은 첫 기록 뱃지를 받지 못한다. 서비스가 2026-10에 시작해 지금은 빠지는 회원이 없다.
 *
 * <p>여기에 {@code @Transactional}을 두지 않는다. {@code award}는 바깥 트랜잭션이 있으면 예외를 던진다. 회원 목록 읽기와 조건 확인은
 * 호출마다의 짧은 읽기 트랜잭션이고, 시각 채우기만 {@link TransactionTemplate}으로 짧게 연다.
 *
 * <p>한 회원이 실패하면 회원 ID와 함께 오류 로그를 남기고 다음 회원으로 넘어간다. 실패가 하나라도 있으면 시각을 채우지 않아 다음 서버 시작 때 처음부터 다시 확인한다.
 */
@Slf4j
@Service
public class BadgeBackfillService {

    /** 한 번에 읽는 회원 수 */
    static final int PAGE_SIZE = 100;

    /** 회원을 확인하는 조건. 지금 DB의 기록으로 다시 계산할 수 있는 것만이다 */
    private static final Set<String> MEMBER_CHECK_KINDS =
            Set.of("FIRST_RECORD", "VOLUME_KG", "PROTEIN_G");

    private final BadgeRepository badges;
    private final GrowthRecordRepository growthRecords;
    private final BadgeAwarder badgeAwarder;
    private final GrowthAwardTime awardTime;
    private final TransactionTemplate writeTx;

    public BadgeBackfillService(
            BadgeRepository badges,
            GrowthRecordRepository growthRecords,
            BadgeAwarder badgeAwarder,
            GrowthAwardTime awardTime,
            PlatformTransactionManager transactionManager) {
        this.badges = badges;
        this.growthRecords = growthRecords;
        this.badgeAwarder = badgeAwarder;
        this.awardTime = awardTime;
        this.writeTx = new TransactionTemplate(transactionManager);
    }

    /**
     * 확인하지 않은 정의가 있으면 기존 회원에게 지급하고, 실패가 없으면 그 정의들을 확인함으로 기록한다.
     *
     * @return 이번 실행이 확인한 정의 수, 회원 수, 실패한 회원 수. 확인할 정의가 없으면 모두 0
     */
    public Result run() {
        long startedAt = System.nanoTime();
        List<Badge> pending = badges.findAllByBackfilledAtIsNullOrderByIdAsc();
        if (pending.isEmpty()) {
            return new Result(0, 0, 0, false);
        }
        Set<Long> memberCheckIds =
                pending.stream()
                        .filter(badge -> MEMBER_CHECK_KINDS.contains(badge.getConditionKind()))
                        .map(Badge::getId)
                        .collect(Collectors.toUnmodifiableSet());
        log.info(
                "뱃지 정의의 기존 회원 확인을 시작한다. 정의={}, 회원 확인 정의={}", pending.size(), memberCheckIds.size());

        int members = 0;
        int failed = 0;
        if (!memberCheckIds.isEmpty()) {
            long after = 0L;
            while (true) {
                List<Long> memberIds =
                        growthRecords.findMemberIdsAfter(after, PageRequest.of(0, PAGE_SIZE));
                if (memberIds.isEmpty()) {
                    break;
                }
                for (Long memberId : memberIds) {
                    members++;
                    if (!award(memberId, memberCheckIds)) {
                        failed++;
                    }
                }
                after = memberIds.getLast();
            }
        }

        boolean marked = failed == 0;
        if (marked) {
            markBackfilled(pending);
        }
        log.info(
                "뱃지 정의의 기존 회원 확인을 마쳤다. 정의={}, 회원={}, 실패={}, 확인함 기록={}, 걸린 시간={}ms",
                pending.size(),
                members,
                failed,
                marked,
                Duration.ofNanos(System.nanoTime() - startedAt).toMillis());
        return new Result(pending.size(), members, failed, marked);
    }

    /**
     * 그 회원이 지금 조건을 채운 뱃지 가운데 이번에 확인할 정의만 지급한다.
     *
     * @return 예외 없이 확인했으면 true
     */
    private boolean award(Long memberId, Set<Long> memberCheckIds) {
        try {
            List<Badge> badges =
                    badgeAwarder.eligible(memberId).stream()
                            .filter(badge -> memberCheckIds.contains(badge.getId()))
                            .toList();
            badgeAwarder.award(memberId, badges);
            return true;
        } catch (RuntimeException e) {
            log.error("기존 회원의 뱃지 확인에 실패했다. 다음 서버 시작 때 다시 확인한다. memberId={}", memberId, e);
            return false;
        }
    }

    /** 이번에 읽은 정의만 기록한다. 도는 사이에 시드가 넣은 새 정의는 비어 있는 채로 남아 다음 시작 때 확인된다 */
    private void markBackfilled(List<Badge> pending) {
        List<Long> ids = pending.stream().map(Badge::getId).toList();
        LocalDateTime now = awardTime.now();
        writeTx.executeWithoutResult(
                status -> badges.findAllById(ids).forEach(badge -> badge.markBackfilled(now)));
    }

    /**
     * 실행 결과.
     *
     * @param definitions 이번에 확인한 정의 수
     * @param members 확인한 회원 수. 회원 확인이 필요 없는 정의뿐이면 0
     * @param failedMembers 확인에 실패한 회원 수
     * @param marked 정의를 확인함으로 기록했으면 true
     */
    public record Result(int definitions, int members, int failedMembers, boolean marked) {}
}
