package com.ssafy.kkugi.global.security.jwt;

import java.time.Duration;
import java.util.Optional;

/**
 * 유효한 리프레시 토큰의 화이트리스트와 회전 기록(docs/design/auth.md 2장, 5.3절). 운영 구현은 Redis이고, 테스트는 메모리 구현을 쓴다.
 *
 * <p>키는 회원 ID와 토큰 ID({@code jti})다. 재발급은 이전 토큰 ID를 지우고 새 ID를 넣는 회전이고, 로그아웃은 회원의 토큰 ID와 회전 기록을 모두
 * 지운다. 회전 기록은 이전 토큰 ID의 후계 토큰 ID다. 재발급 응답이 유실된 클라이언트가 이전 토큰으로 다시 오면 후계가 아직 쓰이지 않았는지 보는 데 쓴다
 * (S15P31E101-196).
 */
public interface RefreshTokenStore {

    void save(long memberId, String jti, Duration ttl);

    boolean contains(long memberId, String jti);

    /** 토큰 ID를 지운다. 같은 토큰을 동시에 지워도 한쪽만 성공하도록, 실제로 지웠을 때만 {@code true}를 돌려준다(원자 연산). */
    boolean remove(long memberId, String jti);

    /** 이전 토큰 ID의 후계를 기록한다. 같은 이전 토큰 ID로 다시 부르면 덮어쓴다. */
    void saveSuccessor(long memberId, String previousJti, String successorJti, Duration ttl);

    /** 이전 토큰 ID의 후계 토큰 ID. 회전 기록이 없으면 비어 있다. */
    Optional<String> findSuccessor(long memberId, String previousJti);

    /** 회원의 토큰 ID와 회전 기록을 모두 지운다. */
    void removeAll(long memberId);
}
