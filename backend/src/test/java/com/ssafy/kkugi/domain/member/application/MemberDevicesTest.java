package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.member.model.MemberDevice;
import com.ssafy.kkugi.domain.member.model.MemberDeviceRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

// S15P31E101-361 플랜 T15·T16. infrastructure/fcm이 쓰는 공개 조회와 거절된 토큰 버리기.
@SpringBootTest
@Transactional
class MemberDevicesTest {

    @Autowired private MemberDevices memberDevices;
    @Autowired private MemberDeviceRepository repository;

    // 다른 테스트 클래스가 커밋한 행이 섞이지 않게 비운다. 테스트 트랜잭션이 끝나면 되돌려진다
    @BeforeEach
    void clear() {
        repository.deleteAllInBatch();
    }

    @Test
    void tokensOf_그_회원의_토큰만() {
        repository.save(MemberDevice.register(1L, "install-1", "t1"));
        repository.save(MemberDevice.register(1L, "install-2", "t2"));
        repository.save(MemberDevice.register(2L, "install-3", "t3"));

        assertThat(memberDevices.tokensOf(1L)).containsExactlyInAnyOrder("t1", "t2");
    }

    @Test
    void discardRejected_넘긴_토큰만_지운다() {
        repository.save(MemberDevice.register(1L, "install-1", "t1"));
        repository.save(MemberDevice.register(1L, "install-2", "t2"));
        repository.save(MemberDevice.register(2L, "install-3", "t3"));
        repository.flush();

        memberDevices.discardRejected(List.of("t1", "t9"));

        assertThat(repository.findAll())
                .extracting(MemberDevice::getFcmToken)
                .containsExactlyInAnyOrder("t2", "t3");
    }
}
