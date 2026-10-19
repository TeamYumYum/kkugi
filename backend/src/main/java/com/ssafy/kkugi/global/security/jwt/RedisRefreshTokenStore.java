package com.ssafy.kkugi.global.security.jwt;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis 화이트리스트. 키는 {@code auth:refresh:{memberId}:{jti}}, 값은 발급 시각, TTL은 리프레시 토큰 수명이다.
 *
 * <p>회원의 키를 모두 지울 때는 {@code KEYS} 대신 {@code SCAN}을 쓴다. 키 수는 회원당 기기 수 정도라 작다.
 */
@Component
@RequiredArgsConstructor
public class RedisRefreshTokenStore implements RefreshTokenStore {

    static final String KEY_PREFIX = "auth:refresh:";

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
    public void removeAll(long memberId) {
        Set<String> keys = new HashSet<>();
        ScanOptions options =
                ScanOptions.scanOptions().match(KEY_PREFIX + memberId + ":*").count(100).build();
        try (Cursor<String> cursor = redisTemplate.scan(options)) {
            cursor.forEachRemaining(keys::add);
        }
        if (!keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    static String key(long memberId, String jti) {
        return KEY_PREFIX + memberId + ":" + jti;
    }
}
