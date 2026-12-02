package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.MemberNotificationRepository;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 보낸 알림을 알림함에 남기는 공개 서비스(REQ-MEMBER-12, 모델 문서 2.2 받은 알림, S15P31E101-603 D2). {@code
 * infrastructure/fcm}이 발송할 때 부른다. 알림함은 Member 것이므로 그 상태는 이 컨텍스트만 바꾼다.
 *
 * <p>트랜잭션을 두지 않는다. 저장은 {@link MemberNotificationWriter}가 새 트랜잭션에서 회원을 쓰기 잠금으로 읽고 하므로, 같은 회원의 저장은
 * 차례로 실행된다. 유일 제약은 그 잠금이 빠졌을 때를 위한 마지막 방어다. 걸리면 한 번 다시 저장해 먼저 만든 행을 덮어쓴다(리뷰 R1 F5, R2 F4).
 */
@Service
@RequiredArgsConstructor
public class MemberNotifications {

    /** 개발 메뉴의 시험 알림 키. 발송 확인용이라 알림함에 남기지 않는다(플랜 D7). */
    static final String TEST_KEY = "TEST";

    private final MemberNotificationWriter writer;
    private final MemberNotificationRepository notifications;

    /**
     * 알림 한 건을 남긴다. 같은 키가 있으면 내용과 보낸 시각을 덮어쓰고 안 읽음으로 돌린다. 회원이 없거나 탈퇴했으면 남기지 않는다.
     *
     * @param data 폰이 화면을 열 때 쓰는 추가 데이터
     */
    public void record(
            Long memberId, String key, String title, String body, Map<String, String> data) {
        if (TEST_KEY.equals(key)) {
            return;
        }
        try {
            writer.upsert(memberId, key, title, body, data);
        } catch (DataIntegrityViolationException e) {
            writer.upsert(memberId, key, title, body, data);
        }
    }

    /** 주어진 키 가운데 이 회원의 알림함에 이미 있는 키를 돌려준다. Growth 보상 대사(S15P31E101-804)가 뱃지마다 알림이 남았는지 확인할 때 쓴다. */
    @Transactional(readOnly = true)
    public Set<String> existingKeys(Long memberId, Collection<String> keys) {
        if (keys.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(notifications.findKeysIn(memberId, keys));
    }

    /** 최초 알림을 남긴다. 재전달된 알림은 내용과 시각, 읽음 상태를 그대로 둔다. */
    public void recordOnce(
            Long memberId, String key, String title, String body, Map<String, String> data) {
        writer.insertIfAbsent(memberId, key, title, body, data);
    }
}
