package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.MemberNotification;
import com.ssafy.kkugi.domain.member.model.MemberNotificationRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원이 자기 알림함을 보고 읽음으로 한다(S15P31E101-603 D9). 남의 알림은 보이지 않고 바꿀 수도 없다. */
@Service
@RequiredArgsConstructor
public class MemberNotificationService {

    private final MemberNotificationRepository notificationRepository;
    private final MemberClock clock;

    /** 보낸 시각 최신순 한 페이지. */
    @Transactional(readOnly = true)
    public Page<MemberNotification> list(Long memberId, int page, int size) {
        return notificationRepository.findPageByMemberId(memberId, PageRequest.of(page, size));
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long memberId) {
        return notificationRepository.countByMemberIdAndReadAtIsNull(memberId);
    }

    /** 그 알림을 읽음으로 한다. 이미 읽었으면 그대로다. 없거나 남의 알림이면 404다. */
    @Transactional
    public void markRead(Long memberId, Long notificationId) {
        notificationRepository
                .findByIdAndMemberId(notificationId, memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "알림을 찾을 수 없다"))
                .markRead(clock.now());
    }

    /** 안 읽은 알림을 모두 읽음으로 한다. */
    @Transactional
    public void markAllRead(Long memberId) {
        notificationRepository.markAllRead(memberId, clock.now());
    }
}
