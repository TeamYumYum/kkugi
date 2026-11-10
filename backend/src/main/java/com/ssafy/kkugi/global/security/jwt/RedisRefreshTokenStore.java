package com.ssafy.kkugi.global.security.jwt;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis 화이트리스트와 회전 기록.
 *
 * <ul>
 *   <li>화이트리스트: 키 {@code auth:refresh:{memberId}:{jti}}, 값은 발급 시각
 *   <li>회전 기록: 키 {@code auth:refresh-next:{memberId}:{이전 jti}}, 값은 후계 jti
 * </ul>
 *
 * <p>TTL은 둘 다 리프레시 토큰 수명이다. 회원의 키를 모두 지울 때는 {@code KEYS} 대신 {@code SCAN}을 쓴다. 화이트리스트 키는 회원당 기기 수
 * 정도다. 회전 기록은 재발급마다 하나씩 생겨 14일 동안 남으므로, 자주 쓰는 기기는 수백 개까지 쌓인다. 지금 회원 규모에서는 SCAN 비용이 문제되지
 * 않는다(S15P31E101-196 리뷰 U3). 화이트리스트 패턴 {@code auth:refresh:{memberId}:*}는 회전 기록 키에 맞지 않으므로 두 패턴을 따로
 * 훑는다.
 */
@Component
@RequiredArgsConstructor
public class RedisRefreshTokenStore implements RefreshTokenStore {

    static final String KEY_PREFIX = "auth:refresh:";
    static final String SUCCESSOR_KEY_PREFIX = "auth:refresh-next:";

    private final StringRedisTemplate redisTemplate;

    @Override
    public void save(long memberId, String jti, Duration ttl) {
        redisTemplate.opsForValue().set(key(memberId, jti), Instant.now().toString(), ttl);
    }

    @Override
    public boolean contains(long memberId, String jti) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(key(memberId, jti)));
    }

    @Override
    public boolean remove(long memberId, String jti) {
        return Boolean.TRUE.equals(redisTemplate.delete(key(memberId, jti)));
    }

    @Override
    public void saveSuccessor(
            long memberId, String previousJti, String successorJti, Duration ttl) {
        redisTemplate.opsForValue().set(successorKey(memberId, previousJti), successorJti, ttl);
    }

    @Override
    public Optional<String> findSuccessor(long memberId, String previousJti) {
        return Optional.ofNullable(
                redisTemplate.opsForValue().get(successorKey(memberId, previousJti)));
    }

    @Override
    public void removeAll(long memberId) {
        Set<String> keys = new HashSet<>();
        scanInto(keys, KEY_PREFIX + memberId + ":*");
        scanInto(keys, SUCCESSOR_KEY_PREFIX + memberId + ":*");
        if (!keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    private void scanInto(Set<String> keys, String pattern) {
        ScanOptions options = ScanOptions.scanOptions().match(pattern).count(100).build();
        try (Cursor<String> cursor = redisTemplate.scan(options)) {
            cursor.forEachRemaining(keys::add);
        }
    }

    static String key(long memberId, String jti) {
        return KEY_PREFIX + memberId + ":" + jti;
    }

    static String successorKey(long memberId, String previousJti) {
        return SUCCESSOR_KEY_PREFIX + memberId + ":" + previousJti;
    }
}
