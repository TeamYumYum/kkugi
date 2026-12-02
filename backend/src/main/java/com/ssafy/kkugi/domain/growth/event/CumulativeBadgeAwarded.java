package com.ssafy.kkugi.domain.growth.event;

/**
 * 누적 뱃지(누적 단백질 {@code PROTEIN_G}, 누적 볼륨 {@code VOLUME_KG})를 지급했다(REQ-GROWTH-08, S15P31E101-804).
 *
 * <p>지급 트랜잭션 안에서 {@code DurableEventPublisher}로 발행한다. 획득 행과 발행 기록이 함께 커밋되므로, 지급 커밋 직후 서버가 꺼져도 알림함
 * 기록이 사라지지 않는다. 전에는 커밋 뒤 콜백에서 알림함에 남겨, 커밋과 콜백 사이에 서버가 꺼지면 뱃지는 있는데 알림은 영영 없었다. 알림 키와 본문은 첫 기록 뱃지와
 * 같다({@link FirstRecordBadgeAwarded#notificationKey}).
 */
public record CumulativeBadgeAwarded(
        Long memberId, Long badgeId, String badgeName, boolean syntheticMember) {}
