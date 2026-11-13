package com.ssafy.kkugi.global.properties;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 로컬 개발용 가짜 사진 인식 설정 {@code kkugi.ai.vision.fake.*}. 로컬 FastAPI에는 Vision 모델이 없어 인식이 항상 실패하므로, 켜면
 * Spring이 FastAPI 대신 정해 둔 결과를 돌려준다. {@code application-local.yml}만 켜고 배포 설정은 켜지 않는다.
 *
 * @param enabled 켜면 FastAPI를 부르지 않고 가짜 인식기를 쓴다. 기본 꺼짐
 * @param mode 돌려줄 결과
 * @param foods {@code RECOGNIZED}에서 순위대로 돌려줄 음식 이름 1~3개. Meal이 같은 이름의 음식을 음식 목록에서 찾으므로 seed에 있는 이름을
 *     쓴다
 * @param regions {@code RECOGNIZED}에서 돌려줄 영역 수. 1이면 사진 전체 영역 하나이고, 2 이상이면 상자가 있는 영역을 그 수만큼
 *     돌려준다(영역마다 {@code foods}를 한 칸씩 돌린 후보). 기본 1(S15P31E101-661)
 * @param delay 응답 전에 기다리는 시간. 폰의 인식 중 상태를 보려고 쓴다. 기본 0
 */
@ConfigurationProperties(prefix = "kkugi.ai.vision.fake")
public record FakeVisionProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("RECOGNIZED") Mode mode,
        @DefaultValue({"김치찌개", "비빔밥", "된장찌개"}) List<String> foods,
        @DefaultValue("1") int regions,
        @DefaultValue("0s") Duration delay) {
    @org.springframework.boot.context.properties.bind.ConstructorBinding
    public FakeVisionProperties {}

    /** 영역 수를 모르는 호출자의 생성 방식을 유지한다. 사진 전체 영역 하나다. */
    public FakeVisionProperties(boolean enabled, Mode mode, List<String> foods, Duration delay) {
        this(enabled, mode, foods, 1, delay);
    }

    /** 가짜 인식기가 돌려줄 결과. */
    public enum Mode {
        /** {@code foods}를 후보로 인식에 성공한다. */
        RECOGNIZED,
        /** 인식 서버에 닿지 않은 것처럼 실패한다. */
        FAILED,
        /** 응답 시간이 지난 것처럼 실패한다. */
        TIMEOUT
    }
}
