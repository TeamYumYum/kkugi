package com.ssafy.kkugi.global.security.jwt;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 테스트용 화이트리스트. Redis 없이 {@link AuthTokenService}의 회전·폐기 동작을 확인한다. TTL은 보지 않는다. */
public class InMemoryRefreshTokenStore implements RefreshTokenStore {

    private final Set<String> keys = ConcurrentHashMap.newKeySet();

    @Override
    public void save(long memberId, String jti, Duration ttl) {
        keys.add(key(memberId, jti));
    }

    @Override
    public boolean contains(long memberId, String jti) {
        return keys.contains(key(memberId, jti));
    }

    @Override
    public boolean remove(long memberId, String jti) {
        return keys.remove(key(memberId, jti));
    }

    @Override
    public void removeAll(long memberId) {
        keys.removeIf(key -> key.startsWith(memberId + ":"));
    }

    public int size() {
        return keys.size();
    }

    private static String key(long memberId, String jti) {
        return memberId + ":" + jti;
    }
}
