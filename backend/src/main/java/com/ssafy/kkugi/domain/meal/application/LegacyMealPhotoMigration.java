package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.LegacyMealPhotoRepository;
import com.ssafy.kkugi.domain.meal.model.LegacyMealPhotoRepository.LegacyMealPhotoRow;
import com.ssafy.kkugi.domain.meal.model.MealPhotoObjectKey;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.domain.meal.model.PhotoGpsRemover;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * S3로 옮기기 전에 DB에 바이트로 저장된 식사 사진을 S3로 옮긴다(S15P31E101-390). 서버 시작 때 한 번 돈다. 옮길 사진이 없으면 쿼리 한 번으로 끝난다.
 *
 * <p>한 행은 GPS 제거 → 새 키로 저장소 저장 → 키 쓰기·바이트 비우기 차례다. 그 전 사진에는 GPS가 남았을 수 있어(S15P31E101-328) 지운 뒤에만
 * 올린다. 구조가 깨져 GPS를 지웠다고 확신할 수 없는 사진은 옮기지 않고 그대로 둔다. 그 사진은 주소도 계속 없다. 저장소에 쓰지 못한 사진도 그대로 두고 다음 시작 때
 * 다시 시도한다. 키는 아직 키가 없는 행에만 쓰므로, 둘이 같은 행을 옮기면 늦은 쪽이 올린 객체만 가리키는 곳 없이 남는다.
 *
 * <p>실패해도 서버 시작을 막지 않는다. {@code kkugi.storage.photo.migrate-legacy=false}면 등록되지 않는다.
 */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "kkugi.storage.photo.migrate-legacy",
        havingValue = "true",
        matchIfMissing = true)
public class LegacyMealPhotoMigration {

    /** 한 번에 읽는 행 수. 행마다 바이트가 최대 10MiB라 많이 읽지 않는다. */
    static final int BATCH_SIZE = 50;

    private final LegacyMealPhotoRepository repository;
    private final MealPhotoStorage storage;
    private final TransactionTemplate transaction;
    private final int batchSize;

    @Autowired
    public LegacyMealPhotoMigration(
            LegacyMealPhotoRepository repository,
            MealPhotoStorage storage,
            PlatformTransactionManager transactionManager) {
        this(repository, storage, transactionManager, BATCH_SIZE);
    }

    LegacyMealPhotoMigration(
            LegacyMealPhotoRepository repository,
            MealPhotoStorage storage,
            PlatformTransactionManager transactionManager,
            int batchSize) {
        this.repository = repository;
        this.storage = storage;
        this.transaction = new TransactionTemplate(transactionManager);
        this.batchSize = batchSize;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        try {
            migrate();
        } catch (RuntimeException e) {
            // 대상 조회 같은 전체 실패다. 서버 시작을 막지 않고 다음 시작 때 다시 시도한다
            log.error("옛 식사 사진을 S3로 옮기지 못했다. 다음 시작 때 다시 시도한다.", e);
        }
    }

    /** 옮길 수 있는 사진을 모두 옮기고 결과를 센다. */
    public Result migrate() {
        long afterId = 0;
        int reads = 0;
        int migrated = 0;
        int skipped = 0;
        int failed = 0;
        int orphaned = 0;
        while (true) {
            long from = afterId;
            List<LegacyMealPhotoRow> rows =
                    transaction.execute(status -> repository.findLegacyRows(from, batchSize));
            reads++;
            if (rows == null || rows.isEmpty()) {
                break;
            }
            for (LegacyMealPhotoRow row : rows) {
                afterId = row.id();
                switch (migrate(row)) {
                    case MIGRATED -> migrated++;
                    case SKIPPED -> skipped++;
                    case FAILED -> failed++;
                    case ORPHANED -> orphaned++;
                }
            }
        }
        Result result = new Result(reads, migrated, skipped, failed, orphaned);
        if (result.migrated() + result.skipped() + result.failed() + result.orphaned() > 0) {
            log.info(
                    "옛 식사 사진 이관을 마쳤다. 옮김={}, 건너뜀(GPS 확인 불가)={}, 실패={}, 이미 옮겨짐={}",
                    migrated,
                    skipped,
                    failed,
                    orphaned);
        }
        return result;
    }

    private Outcome migrate(LegacyMealPhotoRow row) {
        PhotoFormat format = row.format();
        byte[] withoutGps;
        try {
            withoutGps = PhotoGpsRemover.remove(row.content(), format);
        } catch (PhotoGpsRemover.BrokenPhotoException e) {
            log.warn("GPS를 지웠다고 확인할 수 없는 옛 사진이라 옮기지 않는다. photoId={}", row.id());
            return Outcome.SKIPPED;
        }
        String key = MealPhotoObjectKey.generate(format);
        try {
            storage.store(key, withoutGps, format);
        } catch (RuntimeException e) {
            log.warn("옛 사진을 저장소에 쓰지 못했다. 다음 시작 때 다시 시도한다. photoId={}", row.id(), e);
            return Outcome.FAILED;
        }
        Integer updated = transaction.execute(status -> repository.moveToStorage(row.id(), key));
        if (updated == null || updated == 0) {
            log.warn(
                    "다른 실행이 먼저 옮긴 사진이다. 이번에 올린 사진은 가리키는 곳 없이 남았다. photoId={}, key={}",
                    row.id(),
                    key);
            return Outcome.ORPHANED;
        }
        return Outcome.MIGRATED;
    }

    private enum Outcome {
        MIGRATED,
        SKIPPED,
        FAILED,
        ORPHANED
    }

    /**
     * 한 번 실행의 결과.
     *
     * @param reads 묶음을 읽은 횟수. 마지막 빈 읽기를 포함한다
     * @param migrated 옮긴 사진 수
     * @param skipped GPS를 지웠다고 확인할 수 없어 옮기지 않은 사진 수
     * @param failed 저장소에 쓰지 못한 사진 수
     * @param orphaned 다른 실행이 먼저 옮겨 이번 객체가 가리키는 곳 없이 남은 수
     */
    public record Result(int reads, int migrated, int skipped, int failed, int orphaned) {}
}
