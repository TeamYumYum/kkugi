package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealIdempotencyKey;
import com.ssafy.kkugi.domain.meal.model.MealIdempotencyKeyRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 식사 수정·삭제의 멱등 키. {@link #begin}과 {@link #abort}는 쓰기 트랜잭션과 따로 커밋한다. 성공 응답은 {@link #complete}가 식사
 * 쓰기와 같은 트랜잭션에서 남겨, 커밋 뒤에 응답이 유실되어도 재시도가 원래 성공을 다시 받게 한다.
 */
@Component
public class MealIdempotencyService {

    private final MealIdempotencyKeyRepository repository;
    private final MealClock clock;
    private final MealIdempotencySnapshot snapshot;
    private final MealPhotoLookup photoLookup;

    MealIdempotencyService(
            MealIdempotencyKeyRepository repository,
            MealClock clock,
            MealIdempotencySnapshot snapshot,
            MealPhotoLookup photoLookup) {
        this.repository = repository;
        this.clock = clock;
        this.snapshot = snapshot;
        this.photoLookup = photoLookup;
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
     * 키가 없으면 빈 값이다. 이미 성공한 같은 요청이면 보관한 결과를 돌려준다. 새로 쓰기 시작하면 시작 줄을 따로 커밋한다. 보관한 결과의 사진 주소는 만료됐을 수 있어
     * 지금 새로 서명한다.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<ChangedMeal> beginChange(long memberId, MealIdempotencyRequest request) {
        return begin(memberId, request).map(row -> replayChange(memberId, row));
    }

    private ChangedMeal replayChange(long memberId, MealIdempotencyKey row) {
        ChangedMeal stored = snapshot.readChange(row);
        return stored.withPhoto(photoLookup.withFreshUrl(memberId, stored.photo()));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean beginDelete(long memberId, MealIdempotencyRequest request) {
        Optional<MealIdempotencyKey> existing = begin(memberId, request);
        return existing.isPresent();
    }

    private Optional<MealIdempotencyKey> begin(long memberId, MealIdempotencyRequest request) {
        if (request == null) {
            return Optional.empty();
        }
        LocalDateTime now = clock.now();
        MealIdempotencyKey existing =
                repository.findByMemberIdAndIdempotencyKey(memberId, request.key()).orElse(null);
        if (existing != null && existing.isExpired(now)) {
            repository.delete(existing);
            existing = null;
        }
        if (existing == null) {
            try {
                repository.save(
                        MealIdempotencyKey.start(
                                memberId, request.key(), request.fingerprint(), now));
                return Optional.empty();
            } catch (DataIntegrityViolationException e) {
                existing =
                        repository
                                .findByMemberIdAndIdempotencyKey(memberId, request.key())
                                .orElseThrow(() -> e);
            }
        }
        if (!existing.fingerprintMatches(request.fingerprint())) {
            throw new MealIdempotencyException.KeyReused();
        }
        if (existing.isSucceeded()) {
            return Optional.of(existing);
        }
        throw new MealIdempotencyException.InProgress();
    }

    /** 실패한 쓰기의 시작 줄을 지워, 같은 키로 다시 시도할 수 있게 한다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void abort(long memberId, MealIdempotencyRequest request) {
        if (request == null) {
            return;
        }
        repository
                .findByMemberIdAndIdempotencyKey(memberId, request.key())
                .filter(row -> !row.isSucceeded())
                .ifPresent(repository::delete);
    }

    /** 식사 쓰기와 같은 트랜잭션에서 성공 응답을 남긴다. 바깥 트랜잭션이 있어야 한다. */
    public void completeChange(long memberId, MealIdempotencyRequest request, ChangedMeal changed) {
        complete(memberId, request, snapshot.writeChange(changed));
    }

    public void completeDelete(long memberId, MealIdempotencyRequest request) {
        complete(memberId, request, snapshot.writeDelete());
    }

    private void complete(long memberId, MealIdempotencyRequest request, String body) {
        if (request == null) {
            return;
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("멱등 키의 성공 응답은 식사 쓰기와 같은 트랜잭션에서만 남긴다");
        }
        MealIdempotencyKey row =
                repository
                        .findByMemberIdAndIdempotencyKey(memberId, request.key())
                        .orElseThrow(() -> new IllegalStateException("시작하지 않은 멱등 키를 완료할 수 없다"));
        row.succeed(body);
    }
}
