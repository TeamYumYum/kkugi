package com.ssafy.kkugi.domain.meal.model;

import java.sql.Blob;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * S3로 옮기기 전에 DB에 바이트로 저장된 식사 사진을 옮기는 일 전용 저장소(S15P31E101-390). 엔티티는 {@code content}를 매핑하지 않으므로 네이티브
 * 쿼리로 읽고 고친다. 이관이 끝나고 {@code content} 컬럼을 지우면 이 저장소도 지운다.
 */
public interface LegacyMealPhotoRepository extends Repository<MealPhoto, Long> {

    /** 옮길 사진의 ID 한 묶음. {@code afterId}보다 큰 ID를 오름차순으로 읽어, 옮기지 못하고 남은 행을 다시 읽지 않는다. 바이트는 싣지 않는다. */
    @Query(
            value =
                    "select id from meal_photo"
                            + " where object_key is null and content is not null and id > :afterId"
                            + " order by id limit :limit",
            nativeQuery = true)
    List<Number> findLegacyIds(@Param("afterId") long afterId, @Param("limit") int limit);

    /** 옮길 사진 한 장의 원시 행 {@code [format, created_at, content]}. {@link #findLegacyPhoto}로 읽는다. */
    @Query(
            value =
                    "select format, created_at, content from meal_photo"
                            + " where id = :id and object_key is null and content is not null",
            nativeQuery = true)
    List<Object[]> findLegacy(@Param("id") long id);

    /** 옮길 사진 한 장. 그사이 다른 실행이 옮겼으면 비어 있다. 바이트가 {@link Blob}으로 올 수 있어 트랜잭션 안에서 부른다. */
    default Optional<LegacyMealPhotoRow> findLegacyPhoto(long id) {
        return findLegacy(id).stream().findFirst().map(row -> LegacyMealPhotoRow.of(id, row));
    }

    /**
     * 키를 채우고 바이트를 비운다. 아직 키가 없는 행만 고치므로 둘이 같은 행을 옮겨도 키는 한 번만 쓰인다.
     *
     * @return 고친 행 수. 다른 실행이 먼저 옮겼으면 0
     */
    @Modifying
    @Query(
            value =
                    "update meal_photo set object_key = :objectKey, content = null"
                            + " where id = :id and object_key is null",
            nativeQuery = true)
    int moveToStorage(@Param("id") long id, @Param("objectKey") String objectKey);

    /**
     * 옮길 사진 한 장.
     *
     * @param savedMonth 처음 저장된 달(한국 시간). 객체 키의 연·월 경로로 쓴다
     */
    record LegacyMealPhotoRow(long id, PhotoFormat format, YearMonth savedMonth, byte[] content) {

        static LegacyMealPhotoRow of(long id, Object[] row) {
            return new LegacyMealPhotoRow(
                    id, PhotoFormat.valueOf((String) row[0]), month(row[1]), bytes(row[2]));
        }

        private static YearMonth month(Object value) {
            LocalDateTime time =
                    value instanceof Timestamp timestamp
                            ? timestamp.toLocalDateTime()
                            : (LocalDateTime) value;
            return YearMonth.from(time);
        }

        // 드라이버와 방언에 따라 byte[]나 Blob으로 온다
        private static byte[] bytes(Object value) {
            if (value instanceof byte[] bytes) {
                return bytes;
            }
            try {
                Blob blob = (Blob) value;
                return blob.getBytes(1, Math.toIntExact(blob.length()));
            } catch (SQLException e) {
                throw new IllegalStateException("옛 사진 바이트를 읽지 못했다", e);
            }
        }
    }
}
