package com.ssafy.kkugi.global.security.jwt;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 테스트용 화이트리스트와 회전 기록. Redis 없이 {@link AuthTokenService}의 회전·구제·폐기 동작을 확인한다. TTL은 보지 않는다. */
public class InMemoryRefreshTokenStore implements RefreshTokenStore {

    private final Set<String> keys = ConcurrentHashMap.newKeySet();
    private final Map<String, String> successors = new ConcurrentHashMap<>();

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
    public void saveSuccessor(
            long memberId, String previousJti, String successorJti, Duration ttl) {
        successors.put(key(memberId, previousJti), successorJti);
    }

    @Override
    public Optional<String> findSuccessor(long memberId, String previousJti) {
        return Optional.ofNullable(successors.get(key(memberId, previousJti)));
    }

    @Override
    public void removeAll(long memberId) {
        keys.removeIf(key -> key.startsWith(memberId + ":"));
        successors.keySet().removeIf(key -> key.startsWith(memberId + ":"));
    }

    /** 화이트리스트에 남은 토큰 수 */
    public int size() {
        return keys.size();
    }

    /** 회원의 화이트리스트 토큰과 회전 기록 수 */
    public int countOf(long memberId) {
        String prefix = memberId + ":";
        return (int)
                (keys.stream().filter(key -> key.startsWith(prefix)).count()
                        + successors.keySet().stream()
                                .filter(key -> key.startsWith(prefix))
                                .count());
    }

    private static String key(long memberId, String jti) {
        return memberId + ":" + jti;
    }
}
