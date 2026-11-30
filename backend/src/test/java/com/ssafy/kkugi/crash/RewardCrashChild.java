package com.ssafy.kkugi.crash;

import com.ssafy.kkugi.NyamnyamApplication;
import org.springframework.boot.SpringApplication;

/**
 * S15P31E101-804 하네스가 띄웠다 죽이는 서버 프로세스다. 운영과 같은 애플리케이션에 {@link CrashPointHooks}만 더한다. 접속 정보와 강제 종료
 * 지점은 드라이버가 인자, 환경 변수, 시스템 속성으로 넘긴다.
 */
public final class RewardCrashChild {

    private RewardCrashChild() {}

    public static void main(String[] args) {
        new SpringApplication(NyamnyamApplication.class, CrashPointHooks.class).run(args);
    }
}
