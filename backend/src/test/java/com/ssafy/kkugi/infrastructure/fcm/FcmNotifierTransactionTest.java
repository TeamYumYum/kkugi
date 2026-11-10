package com.ssafy.kkugi.infrastructure.fcm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberDeviceRepository;
import com.ssafy.kkugi.domain.member.model.MemberNotificationRepository;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-570 T6·T7. 실제 트랜잭션 관리자와 실제 MemberDevices(트랜잭션 프록시 포함)로, 토큰을 부른 쪽 트랜잭션과 따로 읽는지 본다(리뷰
// U1-U3).
// MemberDevices를 mock으로 바꾸면 그 @Transactional이 빠져 롤백 전용 표시를 재현하지 못하므로 저장소만 바꾼다.
@SpringBootTest
class FcmNotifierTransactionTest {

    private static final long MEMBER = 95_701L;
    private static final PushMessage MESSAGE =
            new PushMessage("WEEKLY_REPORT:2026-11-02", "제목", "본문", Map.of());

    @Autowired private FcmNotifier notifier;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @MockitoBean private FcmClient client;
    @MockitoBean private MemberDeviceRepository memberDeviceRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private MemberNotificationRepository notificationRepository;

    @BeforeEach
    void enable() {
        given(client.enabled()).willReturn(true);
    }

    // T6. 부른 쪽 트랜잭션과 다른 읽기 전용 트랜잭션, 다른 EntityManager에서 읽는다. 그래야 자동 플러시가 부른 쪽 엔티티를 더티 체크하지 않는다
    @Test
    void 토큰은_부른_쪽과_다른_읽기_전용_트랜잭션에서_읽는다() {
        AtomicReference<Object> outerEntityManager = new AtomicReference<>();
        AtomicReference<Object> innerEntityManager = new AtomicReference<>();
        AtomicBoolean innerReadOnly = new AtomicBoolean();
        given(memberDeviceRepository.findFcmTokensByMemberId(MEMBER))
                .willAnswer(
                        invocation -> {
                            innerEntityManager.set(
                                    TransactionSynchronizationManager.getResource(
                                            entityManagerFactory));
                            innerReadOnly.set(
                                    TransactionSynchronizationManager
                                            .isCurrentTransactionReadOnly());
                            return List.of("token-1");
                        });

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            outerEntityManager.set(
                                    TransactionSynchronizationManager.getResource(
                                            entityManagerFactory));
                            notifier.send(MEMBER, MESSAGE);
                        });

        assertThat(innerReadOnly).isTrue();
        assertThat(innerEntityManager.get()).isNotNull().isNotSameAs(outerEntityManager.get());
    }

    // T7. 토큰 조회가 실패해도 부른 쪽 트랜잭션은 롤백 전용이 되지 않고 커밋된다
    @Test
    void 토큰_조회가_실패해도_부른_쪽_트랜잭션은_커밋된다() throws FcmClient.FcmException {
        given(memberDeviceRepository.findFcmTokensByMemberId(MEMBER))
                .willThrow(new IllegalStateException("db down"));
        AtomicBoolean rollbackOnly = new AtomicBoolean(true);

        assertThatCode(
                        () ->
                                new TransactionTemplate(transactionManager)
                                        .executeWithoutResult(
                                                status -> {
                                                    notifier.send(MEMBER, MESSAGE);
                                                    rollbackOnly.set(status.isRollbackOnly());
                                                }))
                .doesNotThrowAnyException();

        assertThat(rollbackOnly).isFalse();
        verify(client, after(200).never()).send(anyList(), anyMap());
    }

    // S15P31E101-603 플랜 T5. 부른 쪽 트랜잭션이 커밋되면 알림함에 남는다. 기기가 없어도 남는다
    @Test
    void 커밋되면_알림함에_남는다() {
        Long memberId = saveMember();
        given(memberDeviceRepository.findFcmTokensByMemberId(memberId)).willReturn(List.of());

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> notifier.send(memberId, MESSAGE));

        assertThat(notificationRepository.findByMemberIdAndNotificationKey(memberId, MESSAGE.key()))
                .isPresent();
    }

    // S15P31E101-603 플랜 T6. 부른 쪽 트랜잭션이 롤백되면 알림함에 남지 않고 보내지도 않는다
    @Test
    void 롤백되면_알림함에_남지_않는다() throws FcmClient.FcmException {
        Long memberId = saveMember();
        given(memberDeviceRepository.findFcmTokensByMemberId(memberId))
                .willReturn(List.of("token-1"));

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            notifier.send(memberId, MESSAGE);
                            status.setRollbackOnly();
                        });

        assertThat(notificationRepository.findByMemberIdAndNotificationKey(memberId, MESSAGE.key()))
                .isEmpty();
        verify(client, after(200).never()).send(anyList(), anyMap());
    }

    private Long saveMember() {
        return memberRepository
                .saveAndFlush(
                        Member.register(SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                .getId();
    }
}
