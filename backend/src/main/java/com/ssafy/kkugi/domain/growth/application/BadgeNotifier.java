package com.ssafy.kkugi.domain.growth.application;

/**
 * 새 뱃지를 받았다고 회원에게 알리는 발송 포트(S15P31E101-616, ADR-0021·0022). 알릴지는 뱃지를 지급한 Growth가 정한다.
 *
 * <p>지급 트랜잭션 안에서 부른다. 구현은 커밋된 뒤에 보내고 롤백되면 보내지 않는다. 구현은 예외를 던지지 않는다. 알림 실패가 지급을 되돌리지 않는다.
 */
public interface BadgeNotifier {

    /**
     * @param memberId 뱃지를 받은 회원
     * @param badgeId 받은 뱃지 정의의 ID. 회원당 한 번만 지급되므로 알림 키로 쓴다
     * @param badgeName 받은 뱃지 이름. 알림 본문에 쓴다
     */
    void notifyAwarded(Long memberId, Long badgeId, String badgeName);
}
