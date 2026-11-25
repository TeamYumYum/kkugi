package com.ssafy.kkugi.crash;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * S15P31E101-804 강제 종료 지점이다. 자식 서버 프로세스({@link RewardCrashChild})만 켠다.
 *
 * <p>정해진 지점을 {@code crash.hit}번째로 지날 때 표준 출력에 {@value #MARKER}를 쓰고 그 스레드를 멈춘다. 드라이버({@link
 * RewardCrashHarnessTest})가 이 줄을 보고 프로세스를 강제 종료한다(Windows TerminateProcess, Linux SIGKILL). 드라이버가
 * 5초 안에 죽이지 않으면 스스로 {@link Runtime#halt}로 끝낸다. 어느 쪽이든 종료 훅, 커밋 뒤 콜백, 실행기 대기열이 돌지 않는다.
 */
enum CrashPoint {
    /** 식사와 발행 기록이 커밋된 직후. 커밋 뒤 즉시 전달을 실행기에 넘기기 전이고, 저장 응답도 나가기 전이다. */
    AFTER_MEAL_COMMIT,
    /** 커밋 직후 즉시 전달을 이벤트 실행기에 넘긴 직후. 메시지는 메모리 대기열과 발행 기록에만 있다. */
    AFTER_PUBLISH,
    /** 뱃지 획득 행이 커밋된 직후. 같은 트랜잭션의 다른 커밋 뒤 콜백(알림, 즉시 전달)이 돌기 전이다. */
    AFTER_REWARD,
    /** 죽이지 않는다. 마지막 복구 서버가 쓴다. */
    NONE;

    static final String MARKER = "CRASHPOINT";

    private static final CrashPoint ARMED =
            CrashPoint.valueOf(System.getProperty("crash.point", "NONE"));
    private static final int HIT = Integer.getInteger("crash.hit", 1);
    private static final AtomicInteger HITS = new AtomicInteger();
    private static final AtomicBoolean FIRED = new AtomicBoolean();

    /** 이 지점을 지난다. 무장한 지점의 정해진 번째이면 돌아오지 않는다. */
    void pass() {
        if (this != ARMED || this == NONE) {
            return;
        }
        if (HITS.incrementAndGet() != HIT || !FIRED.compareAndSet(false, true)) {
            return;
        }
        System.out.println(MARKER + " " + name());
        System.out.flush();
        try {
            Thread.sleep(5_000);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        Runtime.getRuntime().halt(137);
    }
}
