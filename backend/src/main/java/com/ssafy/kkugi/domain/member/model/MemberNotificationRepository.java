package com.ssafy.kkugi.domain.member.model;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberNotificationRepository extends JpaRepository<MemberNotification, Long> {

    Optional<MemberNotification> findByMemberIdAndNotificationKey(
            Long memberId, String notificationKey);

    /** 자기 알림만 찾는다. 남의 알림이면 비어 있다. */
    Optional<MemberNotification> findByIdAndMemberId(Long id, Long memberId);

    /** 보낸 시각 최신순. 시각이 같으면 나중에 만든 행이 먼저다. */
    @Query(
            value =
                    "select n from MemberNotification n where n.memberId = :memberId"
                            + " order by n.sentAt desc, n.id desc",
            countQuery = "select count(n) from MemberNotification n where n.memberId = :memberId")
    Page<MemberNotification> findPageByMemberId(
            @Param("memberId") Long memberId, Pageable pageable);

    long countByMemberIdAndReadAtIsNull(Long memberId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "update MemberNotification n set n.readAt = :readAt"
                    + " where n.memberId = :memberId and n.readAt is null")
    int markAllRead(@Param("memberId") Long memberId, @Param("readAt") LocalDateTime readAt);

    @Modifying
    @Query("delete from MemberNotification n where n.memberId = :memberId")
    int deleteAllByMemberId(@Param("memberId") Long memberId);
}
