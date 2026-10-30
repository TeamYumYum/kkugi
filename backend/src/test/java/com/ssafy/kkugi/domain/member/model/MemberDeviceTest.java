package com.ssafy.kkugi.domain.member.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.junit.jupiter.api.Test;

// S15P31E101-361 플랜 T1~T3. 기기 규칙은 엔티티가 지킨다(ADR-0016).
class MemberDeviceTest {

    @Test
    void register_새_기기() {
        MemberDevice device = MemberDevice.register(1L, "install-x", "token-1");

        assertThat(device.getMemberId()).isEqualTo(1L);
        assertThat(device.getInstallId()).isEqualTo("install-x");
        assertThat(device.getFcmToken()).isEqualTo("token-1");
    }

    @Test
    void reassign_주인과_토큰을_바꾼다() {
        MemberDevice device = MemberDevice.register(1L, "install-x", "token-1");

        device.reassign(2L, "token-2");

        assertThat(device.getMemberId()).isEqualTo(2L);
        assertThat(device.getInstallId()).isEqualTo("install-x");
        assertThat(device.getFcmToken()).isEqualTo("token-2");
    }

    @Test
    void register_빈_토큰_거절() {
        assertThatThrownBy(() -> MemberDevice.register(1L, "install-x", " "))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }
}
