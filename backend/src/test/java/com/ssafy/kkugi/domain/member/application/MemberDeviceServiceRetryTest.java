package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.member.model.MemberDeviceRepository;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

// S15P31E101-361 리뷰 U3·U5(플랜 T25·T26). 동시 등록 경합은 실행 순서에 따라 일어나지 않을 수도 있으므로, 쓰기가 경합 예외를 던진다고 정해 두고
// 재시도 분기를 반드시 실행한다.
class MemberDeviceServiceRetryTest {

    private static final Long MEMBER_ID = 7L;

    private MemberDeviceRegistrar registrar;
    private MemberDeviceService service;

    @BeforeEach
    void setUp() {
        registrar = mock(MemberDeviceRegistrar.class);
        service = new MemberDeviceService(registrar, mock(MemberDeviceRepository.class));
    }

    static Stream<DataAccessException> races() {
        return Stream.of(
                new DataIntegrityViolationException("uk_member_device_install_id"),
                new ObjectOptimisticLockingFailureException("MemberDevice", 1L));
    }

    @ParameterizedTest
    @MethodSource("races")
    void 경합으로_실패하면_한_번_다시_등록한다(DataAccessException race) {
        willThrow(race)
                .willDoNothing()
                .given(registrar)
                .register(MEMBER_ID, "install-x", "token-1");

        assertThatCode(() -> service.register(MEMBER_ID, "install-x", "token-1"))
                .doesNotThrowAnyException();
        verify(registrar, times(2)).register(MEMBER_ID, "install-x", "token-1");
    }

    @ParameterizedTest
    @MethodSource("races")
    void 다시_등록해도_실패하면_그대로_던진다(DataAccessException race) {
        willThrow(race).given(registrar).register(MEMBER_ID, "install-x", "token-1");

        assertThatThrownBy(() -> service.register(MEMBER_ID, "install-x", "token-1"))
                .isSameAs(race);
        verify(registrar, times(2)).register(MEMBER_ID, "install-x", "token-1");
    }

    @Test
    void 경합이_아닌_실패는_다시_등록하지_않는다() {
        willThrow(new IllegalStateException("db down"))
                .given(registrar)
                .register(MEMBER_ID, "install-x", "token-1");

        assertThatThrownBy(() -> service.register(MEMBER_ID, "install-x", "token-1"))
                .isInstanceOf(IllegalStateException.class);
        verify(registrar, times(1)).register(MEMBER_ID, "install-x", "token-1");
    }
}
