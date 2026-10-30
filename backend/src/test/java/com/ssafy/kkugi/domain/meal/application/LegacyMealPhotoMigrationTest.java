package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.meal.application.LegacyMealPhotoMigration.Result;
import com.ssafy.kkugi.domain.meal.model.ExifFixtures;
import com.ssafy.kkugi.domain.meal.model.LegacyMealPhotoRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.domain.meal.model.PhotoGpsRemover;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

// 플랜 T1~T7. 옛 식사 사진(DB 바이트)을 S3로 옮기는 작업(S15P31E101-390).
// 테스트 스키마는 엔티티로 만들어 content 컬럼이 없으므로 컬럼을 더하고 옛 행을 SQL로 넣는다.
@SpringBootTest
class LegacyMealPhotoMigrationTest {

    @Autowired private LegacyMealPhotoRepository repository;
    @Autowired private MealPhotoRecognitionRepository recognitionRepository;
    @Autowired private MealPhotoRecognitionService recognitionService;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationContext context;

    private MealPhotoStorage storage;

    @BeforeEach
    void setUp() {
        jdbc.execute("alter table meal_photo add column if not exists content blob");
        storage = mock(MealPhotoStorage.class);
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from meal_photo_recognition_candidate");
        jdbc.update("delete from meal_photo_recognition");
        jdbc.update("delete from meal_photo");
    }

    // T1
    @Test
    void migratesLegacyRowWithoutGps() {
        byte[] withGps = ExifFixtures.jpegWithGps();
        long id = legacyRow(withGps);

        Result result = migration(50).migrate();

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(storage)
                .store(
                        key.capture(),
                        eq(PhotoGpsRemover.remove(withGps, PhotoFormat.JPEG)),
                        eq(PhotoFormat.JPEG));
        // 객체 키는 처음 저장된 달 경로다
        assertThat(key.getValue()).startsWith("meal-photos/2026/03/").endsWith(".jpeg");
        assertThat(ExifFixtures.hasGpsValue(PhotoGpsRemover.remove(withGps, PhotoFormat.JPEG)))
                .isFalse();
        Map<String, Object> row = row(id);
        assertThat(row.get("object_key")).isEqualTo(key.getValue());
        assertThat(row.get("content")).isNull();
        assertThat(result.migrated()).isEqualTo(1);
    }

    // T2
    @Test
    void skipsBrokenPhoto() {
        byte[] broken = PhotoFixtures.brokenJpeg();
        long id = legacyRow(broken);

        Result result = migration(50).migrate();

        verify(storage, never()).store(anyString(), any(), any());
        assertThat(row(id).get("object_key")).isNull();
        assertThat((byte[]) row(id).get("content")).isEqualTo(broken);
        assertThat(result.skipped()).isEqualTo(1);
        assertThat(result.migrated()).isZero();
    }

    // T3
    @Test
    void keepsRowWhenStorageFails() {
        long id = legacyRow(PhotoFixtures.jpeg());
        willThrow(new BusinessException(ErrorCode.MEAL_PHOTO_STORAGE_UNAVAILABLE))
                .given(storage)
                .store(anyString(), any(), any());

        Result failed = migration(50).migrate();

        assertThat(failed.failed()).isEqualTo(1);
        assertThat(row(id).get("object_key")).isNull();
        assertThat(row(id).get("content")).isNotNull();

        storage = mock(MealPhotoStorage.class);
        Result retried = migration(50).migrate();

        assertThat(retried.migrated()).isEqualTo(1);
        assertThat(row(id).get("object_key")).isNotNull();
    }

    // T4
    @Test
    void doesNotOverwriteMigratedRow() {
        long id = legacyRow(PhotoFixtures.jpeg());
        willAnswer(
                        invocation -> {
                            // 저장하는 사이 다른 실행이 같은 행을 먼저 옮겼다
                            jdbc.update(
                                    "update meal_photo set object_key = ?, content = null where id = ?",
                                    "meal-photos/2026/10/other.jpeg",
                                    id);
                            return null;
                        })
                .given(storage)
                .store(anyString(), any(), any());

        Result result = migration(50).migrate();

        assertThat(result.orphaned()).isEqualTo(1);
        assertThat(row(id).get("object_key")).isEqualTo("meal-photos/2026/10/other.jpeg");
    }

    // T5
    @Test
    void processesInBatches() {
        for (int i = 0; i < 120; i++) {
            legacyRow(PhotoFixtures.jpeg());
        }

        Result result = migration(50).migrate();

        assertThat(result.migrated()).isEqualTo(120);
        // 50, 50, 20, 그리고 남은 것이 없음을 확인하는 빈 읽기
        assertThat(result.reads()).isEqualTo(4);
        verify(storage, times(120)).store(anyString(), any(), eq(PhotoFormat.JPEG));
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from meal_photo where object_key is null",
                                Long.class))
                .isZero();
    }

    // T6
    @Test
    void migratedPhotoGetsUrl() {
        long recognitionId =
                recognitionRepository
                        .save(
                                MealPhotoRecognition.failed(
                                        7L, PhotoFixtures.legacy(), RecognitionFailure.TIMEOUT))
                        .getId();
        long photoId =
                jdbc.queryForObject(
                        "select photo_id from meal_photo_recognition where id = ?",
                        Long.class,
                        recognitionId);
        jdbc.update(
                "update meal_photo set content = ? where id = ?", PhotoFixtures.jpeg(), photoId);
        assertThat(recognitionService.get(7L, recognitionId).photoUrl()).isNull();

        migration(50).migrate();

        assertThat(recognitionService.get(7L, recognitionId).photoUrl())
                .isEqualTo("http://localhost/api/local-photos/" + row(photoId).get("object_key"));
    }

    // T7. 테스트 설정은 migrate-legacy=false, 저장소 LOCAL이다(src/test/resources/application.yml)
    @Test
    void disabledByProperty() {
        assertThat(context.getBeanNamesForType(LegacyMealPhotoMigration.class)).isEmpty();
    }

    // T8. 리뷰 R1 F2. 저장소에 연달아 쓰지 못하면 장애로 보고 멈춘다
    @Test
    void stopsAfterConsecutiveStorageFailures() {
        for (int i = 0; i < 5; i++) {
            legacyRow(PhotoFixtures.jpeg());
        }
        willThrow(new BusinessException(ErrorCode.MEAL_PHOTO_STORAGE_UNAVAILABLE))
                .given(storage)
                .store(anyString(), any(), any());

        Result result = migration(50).migrate();

        assertThat(result.failed()).isEqualTo(LegacyMealPhotoMigration.MAX_CONSECUTIVE_FAILURES);
        assertThat(result.stopped()).isTrue();
        verify(storage, times(LegacyMealPhotoMigration.MAX_CONSECUTIVE_FAILURES))
                .store(anyString(), any(), any());
    }

    // T9. 리뷰 R1 F5, R2 F5. 대상 조회가 실패해도 서버 시작을 막지 않는다
    @Test
    void startupSwallowsFailure() {
        LegacyMealPhotoRepository failing = mock(LegacyMealPhotoRepository.class);
        given(failing.findLegacyIds(anyLong(), anyInt()))
                .willThrow(new IllegalStateException("DB 연결 없음"));
        LegacyMealPhotoMigration migration =
                new LegacyMealPhotoMigration(failing, storage, transactionManager);

        assertThatCode(migration::onStartup).doesNotThrowAnyException();
    }

    // T10. 리뷰 R1 F5, R2 F1·F5. 설정이 없으면 등록되고, 로컬 저장소나 migrate-legacy=false면 등록되지 않는다
    @Test
    void registeredOnlyForS3Storage() {
        ApplicationContextRunner runner =
                new ApplicationContextRunner()
                        .withBean(LegacyMealPhotoRepository.class, () -> repository)
                        .withBean(MealPhotoStorage.class, () -> storage)
                        .withBean(PlatformTransactionManager.class, () -> transactionManager)
                        .withUserConfiguration(LegacyMealPhotoMigration.class);

        runner.run(c -> assertThat(c).hasSingleBean(LegacyMealPhotoMigration.class));
        runner.withPropertyValues("kkugi.storage.photo.type=LOCAL")
                .run(c -> assertThat(c).doesNotHaveBean(LegacyMealPhotoMigration.class));
        runner.withPropertyValues("kkugi.storage.photo.migrate-legacy=false")
                .run(c -> assertThat(c).doesNotHaveBean(LegacyMealPhotoMigration.class));
    }

    private LegacyMealPhotoMigration migration(int batchSize) {
        return new LegacyMealPhotoMigration(repository, storage, transactionManager, batchSize);
    }

    private long legacyRow(byte[] content) {
        jdbc.update(
                "insert into meal_photo (format, size_bytes, content, created_at)"
                        + " values ('JPEG', ?, ?, timestamp '2026-03-15 12:00:00')",
                content.length,
                content);
        return jdbc.queryForObject("select max(id) from meal_photo", Long.class);
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("select object_key, content from meal_photo where id = ?", id);
    }
}
