package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.LegacyMealPhotoRepository;
import com.ssafy.kkugi.domain.meal.model.LegacyMealPhotoRepository.LegacyMealPhotoRow;
import com.ssafy.kkugi.domain.meal.model.MealPhotoObjectKey;
import com.ssafy.kkugi.domain.meal.model.PhotoGpsRemover;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * S3로 옮기기 전에 DB에 바이트로 저장된 식사 사진을 S3로 옮긴다(S15P31E101-390). 서버 시작 때 한 번 돈다. 옮길 사진이 없으면 쿼리 한 번으로 끝난다.
 * 스키마 규칙은 데이터 변경을 Flyway로 하라고 하지만, S3에 올리는 일은 SQL로 할 수 없어 이 작업만 예외다.
 *
 * <p>ID는 묶음으로 읽고 바이트는 한 장씩 읽어, 한 번에 메모리에 올리는 사진은 한 장(최대 10MiB)이다. 한 장은 GPS 제거 → 처음 저장된 달 경로의 새 키로
 * 저장소 저장 → 키 쓰기·바이트 비우기 차례다. 그 전 사진에는 GPS가 남았을 수 있어(S15P31E101-328) 지운 뒤에만 올린다.
 *
 * <p>구조가 깨져 GPS를 지웠다고 확신할 수 없는 사진은 옮기지 않고 그대로 둔다. 그 사진은 주소도 계속 없다. 저장소에 쓰지 못한 사진도 그대로 두고 다음 시작 때 다시
 * 시도하며, 연달아 {@value #MAX_CONSECUTIVE_FAILURES}번 실패하면 저장소 장애로 보고 이번 실행을 멈춘다. 키는 아직 키가 없는 행에만 쓰므로, 둘이
 * 같은 행을 옮기거나 키를 쓰지 못하면 올린 객체가 가리키는 곳 없이 남고 그 키를 로그로 남긴다.
 *
 * <p>저장소가 S3일 때만 등록된다. 로컬 저장소는 컨테이너 임시 디렉터리라 옮긴 뒤 DB 바이트를 지우면 사진을 되돌릴 수 없기 때문이다. {@code
 * kkugi.storage.photo.migrate-legacy=false}여도 등록되지 않는다. 실패해도 서버 시작을 막지 않는다.
 */
@Slf4j
@Component
@ConditionalOnExpression(
        "${kkugi.storage.photo.migrate-legacy:true}"
                + " and '${kkugi.storage.photo.type:S3}'.equalsIgnoreCase('S3')")
public class LegacyMealPhotoMigration {

    /** 작업 잠금 이름. 서버가 여러 대여도 한 대만 돌린다(S15P31E101-509). */
    static final String LOCK = "meal.legacy-photo-migration";

    /** 한 번에 읽는 ID 수. */
    static final int BATCH_SIZE = 50;

    /** 저장소 장애로 보고 멈추는 연속 실패 수. 장애 중에 행마다 시간 제한을 기다리지 않게 한다. */
    static final int MAX_CONSECUTIVE_FAILURES = 3;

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

    @SchedulerLock(name = LOCK, lockAtMostFor = "PT30M")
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
        Counter counter = new Counter();
        long afterId = 0;
        int consecutiveFailures = 0;
        batches:
        while (true) {
            List<Number> ids = repository.findLegacyIds(afterId, batchSize);
            counter.reads++;
            if (ids.isEmpty()) {
                break;
            }
            for (Number id : ids) {
                afterId = id.longValue();
                Outcome outcome = migrate(afterId);
                counter.count(outcome);
                consecutiveFailures = outcome == Outcome.FAILED ? consecutiveFailures + 1 : 0;
                if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                    log.warn("저장소에 연달아 쓰지 못해 옛 사진 이관을 멈춘다. 다음 시작 때 이어서 한다. photoId={}", afterId);
                    counter.stopped = true;
                    break batches;
                }
            }
        }
        Result result = counter.result();
        if (result.migrated() + result.skipped() + result.failed() + result.orphaned() > 0) {
            log.info(
                    "옛 식사 사진 이관을 마쳤다. 옮김={}, 건너뜀(GPS 확인 불가)={}, 실패={}, 가리키는 곳 없는 객체={}, 중단={}",
                    result.migrated(),
                    result.skipped(),
                    result.failed(),
                    result.orphaned(),
                    result.stopped());
        }
        return result;
    }

    private Outcome migrate(long id) {
        Optional<LegacyMealPhotoRow> found =
                transaction.execute(status -> repository.findLegacyPhoto(id));
        if (found == null || found.isEmpty()) {
            // 묶음을 읽은 뒤 다른 실행이 옮겼다
            return Outcome.ALREADY_MOVED;
        }
        LegacyMealPhotoRow row = found.get();
        byte[] withoutGps;
        try {
            withoutGps = PhotoGpsRemover.remove(row.content(), row.format());
        } catch (PhotoGpsRemover.BrokenPhotoException e) {
            log.warn("GPS를 지웠다고 확인할 수 없는 옛 사진이라 옮기지 않는다. photoId={}", id);
            return Outcome.SKIPPED;
        }
        String key = MealPhotoObjectKey.generate(row.format(), row.savedMonth());
        try {
            storage.store(key, withoutGps, row.format());
        } catch (RuntimeException e) {
            log.warn("옛 사진을 저장소에 쓰지 못했다. 다음 시작 때 다시 시도한다. photoId={}", id, e);
            return Outcome.FAILED;
        }
        Integer updated;
        try {
            updated = transaction.execute(status -> repository.moveToStorage(id, key));
        } catch (RuntimeException e) {
            log.warn("옛 사진의 키를 쓰지 못했다. 올린 사진은 가리키는 곳 없이 남았다. photoId={}, key={}", id, key, e);
            return Outcome.ORPHANED;
        }
        if (updated == null || updated == 0) {
            log.warn("다른 실행이 먼저 옮긴 사진이다. 이번에 올린 사진은 가리키는 곳 없이 남았다. photoId={}, key={}", id, key);
            return Outcome.ORPHANED;
        }
        return Outcome.MIGRATED;
    }

    private enum Outcome {
        MIGRATED,
        SKIPPED,
        FAILED,
        ORPHANED,
        ALREADY_MOVED
    }

    private static final class Counter {
        int reads;
        int migrated;
        int skipped;
        int failed;
        int orphaned;
        boolean stopped;

        void count(Outcome outcome) {
            switch (outcome) {
                case MIGRATED -> migrated++;
                case SKIPPED -> skipped++;
                case FAILED -> failed++;
                case ORPHANED -> orphaned++;
                case ALREADY_MOVED -> {}
            }
        }

        Result result() {
            return new Result(reads, migrated, skipped, failed, orphaned, stopped);
        }
    }

    /**
     * 한 번 실행의 결과.
     *
     * @param reads ID 묶음을 읽은 횟수. 마지막 빈 읽기를 포함한다
     * @param migrated 옮긴 사진 수
     * @param skipped GPS를 지웠다고 확인할 수 없어 옮기지 않은 사진 수
     * @param failed 저장소에 쓰지 못한 사진 수
     * @param orphaned 올렸지만 키를 쓰지 못해 가리키는 곳 없이 남은 객체 수
     * @param stopped 저장소에 연달아 쓰지 못해 도중에 멈췄는지
     */
    public record Result(
            int reads, int migrated, int skipped, int failed, int orphaned, boolean stopped) {}
}
