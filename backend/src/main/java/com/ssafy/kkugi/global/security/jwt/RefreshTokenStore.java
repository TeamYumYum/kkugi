package com.ssafy.kkugi.global.security.jwt;

import java.time.Duration;

/**
 * 유효한 리프레시 토큰의 화이트리스트(docs/design/auth.md 2장). 운영 구현은 Redis이고, 테스트는 메모리 구현을 쓴다.
 *
 * <p>키는 회원 ID와 토큰 ID({@code jti})다. 재발급은 이전 토큰 ID를 지우고 새 ID를 넣는 회전이고, 로그아웃은 회원의 토큰 ID를 모두 지운다.
 */
public interface RefreshTokenStore {

    void save(long memberId, String jti, Duration ttl);

    boolean contains(long memberId, String jti);

    /** 토큰 ID를 지운다. 같은 토큰으로 동시에 재발급해도 한 번만 성공하도록, 실제로 지웠을 때만 {@code true}를 돌려준다(원자 연산). */
    boolean remove(long memberId, String jti);

    void removeAll(long memberId);
}
