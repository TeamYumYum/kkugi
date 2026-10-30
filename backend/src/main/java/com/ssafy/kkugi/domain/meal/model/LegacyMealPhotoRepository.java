package com.ssafy.kkugi.domain.meal.model;

import java.sql.Blob;
import java.sql.SQLException;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * S3로 옮기기 전에 DB에 바이트로 저장된 식사 사진을 옮기는 일 전용 저장소(S15P31E101-390). 엔티티는 {@code content}를 매핑하지 않으므로 네이티브
 * 쿼리로 읽고 고친다. 이관이 끝나고 {@code content} 컬럼을 지우면 이 저장소도 지운다.
 */
public interface LegacyMealPhotoRepository extends Repository<MealPhoto, Long> {

    /** 옮길 사진 한 묶음의 원시 행 {@code [id, format, content]}. {@link #findLegacyRows}로 읽는다. */
    @Query(
            value =
                    "select id, format, content from meal_photo"
                            + " where object_key is null and content is not null and id > :afterId"
                            + " order by id limit :limit",
            nativeQuery = true)
    List<Object[]> findLegacy(@Param("afterId") long afterId, @Param("limit") int limit);

    /**
     * 옮길 사진 한 묶음. {@code afterId}보다 큰 ID를 오름차순으로 읽어, 옮기지 못하고 남은 행을 다시 읽지 않는다. 바이트가 {@link Blob}으로 올
     * 수 있어 트랜잭션 안에서 부른다.
     */
    default List<LegacyMealPhotoRow> findLegacyRows(long afterId, int limit) {
        return findLegacy(afterId, limit).stream().map(LegacyMealPhotoRow::of).toList();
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

    /** 옮길 사진 한 행. */
    record LegacyMealPhotoRow(long id, PhotoFormat format, byte[] content) {

        static LegacyMealPhotoRow of(Object[] row) {
            return new LegacyMealPhotoRow(
                    ((Number) row[0]).longValue(),
                    PhotoFormat.valueOf((String) row[1]),
                    bytes(row[2]));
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
