package com.ssafy.kkugi.global.properties;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 식사 사진 저장소 설정 {@code kkugi.storage.photo.*}(S15P31E101-387). 사진은 S3 비공개 경로에 두고, 회원은 GET presigned
 * URL로 S3에서 직접 받는다. 자격 증명은 여기에 두지 않고 환경 변수({@code AWS_ACCESS_KEY_ID}·{@code
 * AWS_SECRET_ACCESS_KEY})로만 받는다.
 *
 * @param type 저장소 구현. 기본은 S3, 로컬 개발과 테스트는 로컬 파일
 * @param urlTtl 사진 읽기 URL의 유효 시간. 기본 10분
 * @param s3 S3 설정
 * @param local 로컬 파일 저장소 설정
 */
@ConfigurationProperties(prefix = "kkugi.storage.photo")
public record PhotoStorageProperties(
        @DefaultValue("S3") Type type,
        @DefaultValue("10m") Duration urlTtl,
        @DefaultValue S3 s3,
        @DefaultValue Local local) {

    /** 저장소 구현. */
    public enum Type {
        S3,
        LOCAL
    }

    /**
     * @param bucket 버킷. 비밀값이 아니다
     * @param region 리전
     * @param timeout S3 호출 하나의 시간 제한
     * @param endpoint S3 주소를 바꿀 때만 쓴다(테스트). 비우면 리전의 기본 주소
     */
    public record S3(
            @DefaultValue("kkugi-storage") String bucket,
            @DefaultValue("ap-northeast-2") String region,
            @DefaultValue("10s") Duration timeout,
            URI endpoint) {}

    /**
     * @param dir 사진 파일을 두는 디렉터리. 비우면 임시 디렉터리 아래 {@code kkugi-photos}
     * @param publicBaseUrl 폰이 서버에 닿는 주소. 사진 URL의 앞부분이다. 에뮬레이터에서 본 로컬 {@code bootRun}이 기본이다
     */
    public record Local(Path dir, @DefaultValue("http://10.0.2.2:8080") String publicBaseUrl) {

        /**
         * 로컬 사진을 인증 없이 내려주는 경로. nginx가 {@code /api/}를 backend로 넘기므로 compose로 띄워도 닿는다. 온보딩 검사({@code
         * /api/v1/**})에는 걸리지 않는다.
         */
        public static final String URL_PATH = "/api/local-photos/";

        public Path dirOrDefault() {
            return dir != null
                    ? dir
                    : Path.of(System.getProperty("java.io.tmpdir"), "kkugi-photos");
        }
    }
}
