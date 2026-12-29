package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealIdempotencyKey;
import com.ssafy.kkugi.domain.meal.model.MealIdempotencyKeyRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 식사 수정·삭제의 멱등 키. {@link #beginChange}·{@link #beginDelete}와 {@link #abort}는 쓰기 트랜잭션과 따로 커밋한다. 성공
 * 응답은 {@link #completeChange}·{@link #completeDelete}가 식사 쓰기와 같은 트랜잭션에서 남겨, 커밋 뒤에 응답이 유실되어도 재시도가 원래
 * 성공을 다시 받게 한다.
 *
 * <p>시작 줄(STARTED)은 쓰기를 맡은 요청의 표시다. 서버가 쓰기 도중에 죽으면 시작 줄만 남는다. 시작한 지 {@code
 * kkugi.meal.idempotency.started-lease}(기본 {@value #DEFAULT_STARTED_LEASE})가 지난 시작 줄은 같은 키·같은 본문의
 * 재시도가 조건부 갱신으로 넘겨받는다. 동시에 넘겨받으려 해도 하나만 성공한다. 넘겨받으면 시작 시각이 바뀌므로, 아직 살아 있던 앞 요청은 완료할 때 자기 줄이 아님을 알고
 * 식사 쓰기를 롤백한다. 그래서 같은 키의 요청이 두 번 적용되지 않는다.
 */
@Slf4j
@Component
public class MealIdempotencyService {

    static final String DEFAULT_STARTED_LEASE = "2m";

    private final MealIdempotencyKeyRepository repository;
    private final MealClock clock;
    private final MealIdempotencySnapshot snapshot;
    private final MealPhotoLookup photoLookup;
    private final Duration startedLease;
    private final TransactionTemplate newTransaction;

    MealIdempotencyService(
            MealIdempotencyKeyRepository repository,
            MealClock clock,
            MealIdempotencySnapshot snapshot,
            MealPhotoLookup photoLookup,
            PlatformTransactionManager transactionManager,
            @Value("${kkugi.meal.idempotency.started-lease:" + DEFAULT_STARTED_LEASE + "}")
                    Duration startedLease) {
        if (startedLease.isNegative() || startedLease.isZero()) {
            throw new IllegalArgumentException("kkugi.meal.idempotency.started-lease는 0보다 커야 한다");
        }
        this.repository = repository;
        this.clock = clock;
        this.snapshot = snapshot;
        this.photoLookup = photoLookup;
        this.startedLease = startedLease;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public static String fingerprint(String... parts) {
        String joined = String.join("\n", parts);
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(joined.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String requireKey(String raw) {
        if (raw == null) {
            return null;
        }
        String key = raw.trim();
        if (key.isEmpty() || key.length() > MealIdempotencyKey.KEY_MAX_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "Idempotency-Key는 1-255자여야 한다");
        }
        return key;
    }

    /**
     * 키가 없으면 둘 다 없는 결과다. 이미 성공한 같은 요청이면 보관한 결과를 돌려준다. 보관한 결과의 사진 주소는 만료됐을 수 있어 지금 새로 서명한다. 새로 쓰기
     * 시작하거나 끝나지 않은 시작 줄을 넘겨받으면 그 줄을 따로 커밋하고, 쓰기에 넘길 {@code lease}를 돌려준다.
     *
     * @throws MealIdempotencyException.KeyReused 같은 키로 다른 본문을 보냈다
     * @throws MealIdempotencyException.InProgress 같은 키의 앞 요청이 아직 처리 중이다
     */
    public MealIdempotencyBegin<ChangedMeal> beginChange(
            long memberId, MealIdempotencyRequest request) {
        return inNewTransaction(memberId, () -> tryBeginChange(memberId, request));
    }

    private MealIdempotencyBegin<ChangedMeal> tryBeginChange(
            long memberId, MealIdempotencyRequest request) {
        Started started = begin(memberId, request);
        if (started.succeeded() != null) {
            return MealIdempotencyBegin.replayOf(replayChange(memberId, started.succeeded()));
        }
        return MealIdempotencyBegin.started(started.lease());
    }

    private ChangedMeal replayChange(long memberId, MealIdempotencyKey row) {
        ChangedMeal stored = snapshot.readChange(row);
        return stored.withPhoto(photoLookup.withFreshUrl(memberId, stored.photo()));
    }

    /** {@link #beginChange}와 같다. 이미 성공한 같은 삭제면 {@code replay}가 {@link Boolean#TRUE}다. */
    public MealIdempotencyBegin<Boolean> beginDelete(
            long memberId, MealIdempotencyRequest request) {
        return inNewTransaction(memberId, () -> tryBeginDelete(memberId, request));
    }

    private MealIdempotencyBegin<Boolean> tryBeginDelete(
            long memberId, MealIdempotencyRequest request) {
        Started started = begin(memberId, request);
        if (started.succeeded() != null) {
            return MealIdempotencyBegin.replayOf(Boolean.TRUE);
        }
        return MealIdempotencyBegin.started(started.lease());
    }

    /**
     * 시작 단계를 새 트랜잭션에서 처리한다. 같은 키의 첫 요청이 동시에 오면 늦은 쪽은 유니크 제약이나 데드락으로 실패한다. 실패한 세션으로는 다시 조회할 수 없으므로,
     * 트랜잭션을 새로 열어 한 번만 재시도한다. 재시도는 앞 요청이 커밋한 줄을 읽어 답한다. 두 번째도 실패하면 그대로 던진다.
     */
    private <T> T inNewTransaction(long memberId, Supplier<T> begin) {
        try {
            return newTransaction.execute(status -> begin.get());
        } catch (DataIntegrityViolationException | ConcurrencyFailureException e) {
            log.info("동시 요청과 충돌해 식사 멱등 키를 다시 시작한다. memberId={}", memberId, e);
            return newTransaction.execute(status -> begin.get());
        }
    }

    /** 이미 성공한 줄이거나, 이번 요청이 차지한 시작 줄의 요청이다. 키가 없으면 둘 다 없다. */
    private record Started(MealIdempotencyKey succeeded, MealIdempotencyRequest lease) {}

    private Started begin(long memberId, MealIdempotencyRequest request) {
        if (request == null) {
            return new Started(null, null);
        }
        // DATETIME(6)에 그대로 담기는 값이어야 완료·취소에서 같은 값으로 비교할 수 있다
        LocalDateTime now = clock.now().truncatedTo(ChronoUnit.MICROS);
        MealIdempotencyKey existing =
                repository.findByMemberIdAndIdempotencyKey(memberId, request.key()).orElse(null);
        if (existing != null && existing.isExpired(now)) {
            repository.deleteExpired(existing.getId(), now);
            existing = null;
        }
        if (existing == null) {
            repository.save(
                    MealIdempotencyKey.start(memberId, request.key(), request.fingerprint(), now));
            return new Started(null, request.withLease(now));
        }
        if (!existing.fingerprintMatches(request.fingerprint())) {
            throw new MealIdempotencyException.KeyReused();
        }
        if (existing.isSucceeded()) {
            return new Started(existing, null);
        }
        if (existing.isStaleStart(now, startedLease)
                && repository.takeOver(
                                existing.getId(),
                                MealIdempotencyKey.Status.STARTED,
                                existing.getCreatedAt(),
                                now,
                                now.plus(MealIdempotencyKey.TTL))
                        == 1) {
            log.warn(
                    "끝나지 않은 식사 멱등 키를 넘겨받았다. memberId={}, previousStartedAt={}, lease={}",
                    memberId,
                    existing.getCreatedAt(),
                    startedLease);
            return new Started(null, request.withLease(now));
        }
        // 아직 처리 중이거나, 다른 재시도가 먼저 넘겨받았거나 그 사이에 완료됐다. 다시 보내면 결과를 받는다
        throw new MealIdempotencyException.InProgress();
    }

    /** 실패한 쓰기의 시작 줄을 지워, 같은 키로 다시 시도할 수 있게 한다. 다른 요청이 넘겨받은 줄은 지우지 않는다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void abort(long memberId, MealIdempotencyRequest lease) {
        if (lease == null || lease.leaseStartedAt() == null) {
            return;
        }
        repository.deleteStart(
                memberId, lease.key(), MealIdempotencyKey.Status.STARTED, lease.leaseStartedAt());
    }

    /**
     * 식사 쓰기와 같은 트랜잭션에서 성공 응답을 남긴다. 바깥 트랜잭션이 있어야 한다. 시작 줄을 잠그고, 그 사이에 다른 요청이 넘겨받았으면 {@link
     * MealIdempotencyException.InProgress}를 던져 식사 쓰기를 롤백한다.
     */
    public void completeChange(long memberId, MealIdempotencyRequest lease, ChangedMeal changed) {
        complete(memberId, lease, snapshot.writeChange(changed));
    }

    public void completeDelete(long memberId, MealIdempotencyRequest lease) {
        complete(memberId, lease, snapshot.writeDelete());
    }

    private void complete(long memberId, MealIdempotencyRequest lease, String body) {
        if (lease == null) {
            return;
        }
        if (lease.leaseStartedAt() == null) {
            throw new IllegalStateException("시작하지 않은 멱등 키를 완료할 수 없다");
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("멱등 키의 성공 응답은 식사 쓰기와 같은 트랜잭션에서만 남긴다");
        }
        MealIdempotencyKey row =
                repository
                        .findForUpdate(memberId, lease.key())
                        .filter(found -> found.isHeldBy(lease.leaseStartedAt()))
                        .orElseThrow(
                                () -> {
                                    log.warn(
                                            "식사 멱등 키를 다른 요청이 넘겨받아 이 쓰기를 되돌린다. memberId={}, startedAt={}",
                                            memberId,
                                            lease.leaseStartedAt());
                                    return new MealIdempotencyException.InProgress();
                                });
        row.succeed(body);
    }
}
