package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberDevice;
import com.ssafy.kkugi.domain.member.model.MemberDeviceRepository;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

// S15P31E101-361 플랜 T4~T12, T27·T28. 테스트 메서드에 트랜잭션을 걸지 않아 등록이 실제로 커밋되고, 동시 등록의 유일 제약 경합과
// 등록·탈퇴의 잠금 경합이 그대로 일어난다. 등록은 회원을 쓰기 잠금으로 읽으므로 실제 회원 행을 만든다(리뷰 U2).
@SpringBootTest
class MemberDeviceServiceTest {

    private Long memberA;
    private Long memberB;

    @Autowired private MemberDeviceService service;
    @Autowired private MemberDevices memberDevices;
    @Autowired private MemberDeviceRepository repository;

    @Autowired private MemberWithdrawer withdrawer;
    @Autowired private MemberRepository memberRepository;

    // 이 테스트는 커밋하므로 앞뒤로 비워 다른 테스트 클래스에 행을 남기지 않는다
    @BeforeEach
    @AfterEach
    void clear() {
        repository.deleteAllInBatch();
    }

    @BeforeEach
    void members() {
        memberA = saveMember();
        memberB = saveMember();
    }

    // 리뷰 U2(플랜 T27). 탈퇴한 회원은 등록할 수 없고 기기가 생기지 않는다
    @Test
    void 탈퇴한_회원은_등록할_수_없다() {
        withdrawer.withdraw(memberA);

        assertThatThrownBy(() -> service.register(memberA, "install-x", "token-1"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_WITHDRAWN);
        assertThat(repository.findAll()).isEmpty();
    }

    // 리뷰 U2(플랜 T28). 등록과 탈퇴가 동시에 와도 어느 순서로 끝나든 탈퇴한 회원의 기기는 남지 않는다
    @Test
    void 등록과_탈퇴가_동시에_와도_기기가_남지_않는다() throws Exception {
        for (int round = 0; round < 5; round++) {
            Long memberId = saveMember();
            CountDownLatch start = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Future<?> registration =
                        pool.submit(
                                () -> {
                                    await(start);
                                    try {
                                        service.register(
                                                memberId, "race-" + memberId, "t-" + memberId);
                                    } catch (BusinessException e) {
                                        assertThat(e.getErrorCode())
                                                .isEqualTo(ErrorCode.MEMBER_WITHDRAWN);
                                    }
                                });
                Future<?> withdrawal =
                        pool.submit(
                                () -> {
                                    await(start);
                                    withdrawer.withdraw(memberId);
                                });
                start.countDown();
                registration.get();
                withdrawal.get();
            } finally {
                pool.shutdownNow();
            }
            assertThat(memberDevices.tokensOf(memberId)).isEmpty();
        }
    }

    @Test
    void 등록하면_기기가_생긴다() {
        service.register(memberA, "install-x", "token-1");

        assertThat(repository.findAll())
                .singleElement()
                .satisfies(device -> assertDevice(device, memberA, "install-x", "token-1"));
    }

    @Test
    void 같은_등록을_다시_보내도_같다() {
        service.register(memberA, "install-x", "token-1");

        service.register(memberA, "install-x", "token-1");

        assertThat(repository.findAll())
                .singleElement()
                .satisfies(device -> assertDevice(device, memberA, "install-x", "token-1"));
    }

    @Test
    void 토큰이_바뀌면_덮어쓴다() {
        service.register(memberA, "install-x", "token-1");

        service.register(memberA, "install-x", "token-2");

        assertThat(repository.findAll())
                .singleElement()
                .satisfies(device -> assertDevice(device, memberA, "install-x", "token-2"));
    }

    @Test
    void 다른_회원이_같은_폰을_등록하면_주인이_바뀐다() {
        service.register(memberA, "install-x", "token-1");

        service.register(memberB, "install-x", "token-2");

        assertThat(repository.findAll())
                .singleElement()
                .satisfies(device -> assertDevice(device, memberB, "install-x", "token-2"));
        assertThat(memberDevices.tokensOf(memberA)).isEmpty();
    }

    @Test
    void 같은_토큰이_다른_설치에_있으면_옮긴다() {
        service.register(memberA, "install-x", "token-1");

        service.register(memberA, "install-y", "token-1");

        assertThat(repository.findAll())
                .singleElement()
                .satisfies(device -> assertDevice(device, memberA, "install-y", "token-1"));
    }

    @Test
    void 같은_설치의_첫_등록이_동시에_와도_하나다() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> registerAfter(start));
            Future<?> second = pool.submit(() -> registerAfter(start));
            start.countDown();

            first.get();
            second.get();
        } finally {
            pool.shutdownNow();
        }
        assertThat(repository.findAll())
                .singleElement()
                .satisfies(device -> assertDevice(device, memberA, "install-x", "token-1"));
    }

    @Test
    void 자기_기기를_해제한다() {
        service.register(memberA, "install-x", "token-1");

        service.unregister(memberA, "install-x");

        assertThat(repository.findAll()).isEmpty();
    }

    @Test
    void 남의_기기는_해제하지_않는다() {
        service.register(memberB, "install-x", "token-1");

        service.unregister(memberA, "install-x");

        assertThat(repository.findAll())
                .singleElement()
                .satisfies(device -> assertDevice(device, memberB, "install-x", "token-1"));
    }

    @Test
    void 없는_기기_해제는_성공한다() {
        service.unregister(memberA, "install-x");

        assertThat(repository.findAll()).isEmpty();
    }

    private void registerAfter(CountDownLatch start) {
        await(start);
        service.register(memberA, "install-x", "token-1");
    }

    private static void await(CountDownLatch start) {
        try {
            start.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private Long saveMember() {
        return memberRepository
                .saveAndFlush(
                        Member.register(SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                .getId();
    }

    private static void assertDevice(
            MemberDevice device, long memberId, String installId, String fcmToken) {
        assertThat(List.of(device.getMemberId(), device.getInstallId(), device.getFcmToken()))
                .containsExactly(memberId, installId, fcmToken);
    }
}
