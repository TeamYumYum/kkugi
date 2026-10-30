package com.ssafy.kkugi.domain.member.model;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberDeviceRepository extends JpaRepository<MemberDevice, Long> {

    Optional<MemberDevice> findByInstallId(String installId);

    Optional<MemberDevice> findByFcmToken(String fcmToken);

    @Query("select d.fcmToken from MemberDevice d where d.memberId = :memberId order by d.id")
    List<String> findFcmTokensByMemberId(@Param("memberId") Long memberId);

    /** 자기 기기만 지운다. 없거나 남의 기기면 0이다(모델 문서 1.1). */
    @Modifying
    @Query("delete from MemberDevice d where d.memberId = :memberId and d.installId = :installId")
    int deleteOwned(@Param("memberId") Long memberId, @Param("installId") String installId);

    /** 같은 토큰을 가진 다른 설치의 기기를 지운다. 벌크 삭제라 다른 요청이 먼저 지웠어도 0행으로 끝난다(리뷰 U3). */
    @Modifying
    @Query("delete from MemberDevice d where d.fcmToken = :fcmToken and d.installId <> :installId")
    int deleteByFcmTokenOnOtherInstall(
            @Param("fcmToken") String fcmToken, @Param("installId") String installId);

    @Modifying
    @Query("delete from MemberDevice d where d.memberId = :memberId")
    int deleteAllByMemberId(@Param("memberId") Long memberId);

    @Modifying
    @Query("delete from MemberDevice d where d.fcmToken in :fcmTokens")
    int deleteAllByFcmTokenIn(@Param("fcmTokens") Collection<String> fcmTokens);
}
