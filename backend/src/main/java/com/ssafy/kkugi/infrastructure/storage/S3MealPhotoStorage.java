package com.ssafy.kkugi.infrastructure.storage;

import com.ssafy.kkugi.domain.meal.application.MealPhotoStorage;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.properties.PhotoStorageProperties;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.EnvironmentVariableCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/**
 * 식사 사진을 S3 비공개 경로에 저장하고 GET presigned URL을 발급한다(S15P31E101-387). 기본 저장소다.
 *
 * <p>자격 증명은 환경 변수 {@code AWS_ACCESS_KEY_ID}·{@code AWS_SECRET_ACCESS_KEY}에서만 읽고, 없거나 비었으면 기동을
 * 멈춘다(Secret 규칙 2장). 개인 {@code ~/.aws} 프로필이나 인스턴스 메타데이터로 넘어가 다른 권한으로 뜨지 않게 SDK 기본 체인을 쓰지 않는다.
 * presigned URL은 서명만 하므로 S3를 부르지 않는다. 그 URL을 가진 사람은 유효 시간 동안 사진을 읽을 수 있으므로, 회원 소유를 확인한 응답에서만 발급한다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "kkugi.storage.photo.type", havingValue = "S3", matchIfMissing = true)
public class S3MealPhotoStorage implements MealPhotoStorage, DisposableBean {

    /** 객체의 Cache-Control. 사진 API가 바이트를 줄 때와 같다. */
    static final String CACHE_CONTROL = "private, no-store";

    private final S3Client client;
    private final S3Presigner presigner;
    private final String bucket;
    private final Duration urlTtl;

    @Autowired
    public S3MealPhotoStorage(PhotoStorageProperties properties) {
        this(properties, EnvironmentVariableCredentialsProvider.create());
    }

    /** 테스트가 고정 자격 증명이나 빈 자격 증명을 넣는다. */
    S3MealPhotoStorage(PhotoStorageProperties properties, AwsCredentialsProvider credentials) {
        requireCredentials(credentials);
        PhotoStorageProperties.S3 s3 = properties.s3();
        Region region = Region.of(s3.region());
        S3ClientBuilder clientBuilder =
                S3Client.builder()
                        .region(region)
                        .credentialsProvider(credentials)
                        .httpClient(
                                UrlConnectionHttpClient.builder()
                                        .connectionTimeout(s3.timeout())
                                        .socketTimeout(s3.timeout())
                                        .build())
                        .overrideConfiguration(config -> config.apiCallTimeout(s3.timeout()));
        S3Presigner.Builder presignerBuilder =
                S3Presigner.builder().region(region).credentialsProvider(credentials);
        if (s3.endpoint() != null) {
            clientBuilder.endpointOverride(s3.endpoint()).forcePathStyle(true);
            presignerBuilder
                    .endpointOverride(s3.endpoint())
                    .serviceConfiguration(
                            S3Configuration.builder().pathStyleAccessEnabled(true).build());
        }
        this.client = clientBuilder.build();
        this.presigner = presignerBuilder.build();
        this.bucket = s3.bucket();
        this.urlTtl = properties.urlTtl();
    }

    @Override
    public void store(String key, byte[] content, PhotoFormat format) {
        PutObjectRequest request =
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType(format.getMediaType())
                        .contentLength((long) content.length)
                        .cacheControl(CACHE_CONTROL)
                        .build();
        try {
            client.putObject(request, RequestBody.fromBytes(content));
        } catch (SdkException e) {
            log.warn("식사 사진을 S3에 저장하지 못했다. key={}", key, e);
            throw new BusinessException(ErrorCode.MEAL_PHOTO_STORAGE_UNAVAILABLE, "사진을 저장하지 못했다");
        }
    }

    @Override
    public String readUrl(String key) {
        GetObjectPresignRequest request =
                GetObjectPresignRequest.builder()
                        .signatureDuration(urlTtl)
                        .getObjectRequest(get -> get.bucket(bucket).key(key))
                        .build();
        return presigner.presignGetObject(request).url().toString();
    }

    @Override
    public void destroy() {
        presigner.close();
        client.close();
    }

    private static void requireCredentials(AwsCredentialsProvider credentials) {
        try {
            credentials.resolveCredentials();
        } catch (SdkException e) {
            throw new IllegalStateException(
                    "S3 자격 증명이 없다. AWS_ACCESS_KEY_ID·AWS_SECRET_ACCESS_KEY를 넣거나"
                            + " kkugi.storage.photo.type=LOCAL로 실행한다",
                    e);
        }
    }
}
