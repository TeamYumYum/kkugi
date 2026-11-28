package com.ssafy.kkugi.domain.workout.model;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 루틴 추천 작업의 상태 전이(S15P31E101-807). 전이 규칙은 모두 여기에 모은다.
 *
 * <ul>
 *   <li>집기: {@code PENDING}이거나 임대가 끝난 {@code RUNNING}을 {@code RUNNING}으로 바꾸고 새 임대를 준다.
 *   <li>끝내기: 임대 토큰이 맞는 {@code RUNNING}만 {@code SUCCEEDED}나 {@code FAILED}로 바꾼다.
 *   <li>다시 대기로: 임대 토큰이 맞는 {@code RUNNING}을 {@code PENDING}으로 돌린다. AI 실패 뒤에는 시도를 세고, 서버 사정으로 끊긴 시도는
 *       세지 않는다.
 *   <li>작업이 끝나면 설문, 체중, 임대를 NULL로 비운다(플랜 결정 10).
 * </ul>
 *
 * <p>임대 만료 판단과 새 만료 시각은 DB의 {@code NOW(6)}로 정한다(플랜 결정 7). MySQL 전용 SQL({@code SKIP LOCKED})을 쓰므로 H2
 * 테스트에서는 부르지 않는다.
 *
 * <p>쓰기 연산은 모두 호출하는 쪽의 트랜잭션 안에서 돌아야 한다. 트랜잭션이 없으면 {@link IllegalStateException}이다. 트랜잭션 경계는
 * application이 소유하기 때문이다. 같은 트랜잭션에서 이 작업의 entity를 먼저 읽었다면, 이 연산 뒤의 entity 값은 낡았다.
 */
public interface AiRoutineRecommendationJobLeaseRepository {

    /**
     * 실행할 작업을 최대 {@code limit}건 집는다. 다른 트랜잭션이 잠근 행은 건너뛰므로 여러 워커가 동시에 불러도 한 작업은 한쪽만 받는다.
     *
     * <p>임대가 끝났는데 시도가 이미 {@link AiRoutineRecommendationJob#MAX_ATTEMPTS}인 행은 실행하지 않고 {@code
     * FAILED}와 {@link AiRoutineRecommendationJob#UNAVAILABLE}로 끝낸다.
     *
     * @param lease 임대 길이. 새 만료 시각은 {@code NOW(6) + lease}다
     * @param now 시도가 다한 행의 {@code finished_at}(서비스의 한국 시간 시계 값)
     */
    ClaimResult claim(int limit, Duration lease, LocalDateTime now);

    /**
     * 추천을 저장하고 작업을 끝낸다. 추천 INSERT와 같은 트랜잭션에서 부른다.
     *
     * @return 바뀐 행 수. 0이면 임대를 잃었으므로 호출하는 쪽은 트랜잭션을 되돌려 추천을 버린다
     */
    int succeed(
            long jobId,
            String leaseToken,
            long recommendationId,
            String comment,
            LocalDateTime finishedAt);

    /**
     * 추천 없이 작업을 끝낸다.
     *
     * @return 바뀐 행 수. 0이면 임대를 잃었다
     */
    int fail(long jobId, String leaseToken, String failureCode, LocalDateTime finishedAt);

    /**
     * 작업을 다시 대기로 돌린다. 시도 수는 그대로 둔다. 이번 시도를 센다는 뜻이다. AI 실패처럼 재시도할 수 있는 실패에 쓴다.
     *
     * <p>서버 사정으로 끊긴 시도에는 {@link #releaseUncounted(long, String)}을 쓴다.
     *
     * @return 바뀐 행 수. 0이면 임대를 잃었다
     */
    int release(long jobId, String leaseToken);

    /**
     * 작업을 다시 대기로 돌리고 시도 수를 1 되돌린다. 이번 시도를 세지 않는다는 뜻이다. 시도 수는 0 아래로 내려가지 않는다.
     *
     * <p>워커 종료(drain)나 실행기 거부처럼 서버 사정으로 끊긴 시도에 쓴다. 이 시도를 세면, 두 번째 시도 중에 종료로 돌린 작업은 다음 집기에서 시도가 다했다고
     * 보고 실행 없이 {@code FAILED}로 끝난다(S15P31E101-807 플랜 7장 2026-11-28). 대신 배포가 겹칠 때마다 AI 호출이 더 들 수 있고,
     * 그 상한은 배포 횟수다.
     *
     * <p>조건은 {@link #release(long, String)}과 같다. 임대 토큰이 맞는 {@code RUNNING}만 바꾼다.
     *
     * @return 바뀐 행 수. 0이면 임대를 잃었고 시도 수도 바뀌지 않는다
     */
    int releaseUncounted(long jobId, String leaseToken);

    /** {@code finished_at}이 {@code cutoff}보다 이전인 끝난 작업을 지운다. 지운 행 수를 돌려준다. */
    int deleteFinishedBefore(LocalDateTime cutoff);

    /**
     * 집은 작업 하나.
     *
     * @param attempts 이번 시도를 더한 시도 수
     * @param resumed 임대가 끝난 {@code RUNNING}을 이어받았으면 참
     */
    record ClaimedJob(long id, long memberId, String leaseToken, int attempts, boolean resumed) {}

    /**
     * 집기 결과.
     *
     * @param claimed 이번에 실행할 작업
     * @param exhaustedIds 시도가 다해 {@code FAILED}로 끝낸 작업
     */
    record ClaimResult(List<ClaimedJob> claimed, List<Long> exhaustedIds) {}
}
