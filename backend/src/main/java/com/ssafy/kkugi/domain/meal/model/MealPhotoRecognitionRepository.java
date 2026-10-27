package com.ssafy.kkugi.domain.meal.model;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * 사진 인식 저장소. 회원이 쓰는 조회는 모두 회원 ID를 조건으로 넣어 다른 회원의 사진 인식이 읽히지 않게 한다(REQ-NF-02). 이름이 {@code
 * Recognized}로 시작하는 조회만 예외로 회원 조건이 없으며, Admin 공개 조회(docs/design/models/meal.md 6장)만 쓴다.
 */
public interface MealPhotoRecognitionRepository extends Repository<MealPhotoRecognition, Long> {

    /** 사진도 함께 저장한다. */
    MealPhotoRecognition save(MealPhotoRecognition recognition);

    /** 그 회원의 사진 인식을 후보와 함께 읽는다. 사진 바이트는 싣지 않는다. */
    @EntityGraph(attributePaths = "candidates")
    Optional<MealPhotoRecognition> findByIdAndMemberId(Long id, Long memberId);

    /** 그 회원의 사진 인식 여럿을 후보와 함께 한 번에 읽는다. 식사 목록이 식사 수만큼 쿼리를 내지 않게 한다. */
    @EntityGraph(attributePaths = "candidates")
    List<MealPhotoRecognition> findByIdInAndMemberId(Collection<Long> ids, Long memberId);

    /** 그 회원의 사진 인식에 붙은 사진을 읽는다. */
    @Query("select r.photo from MealPhotoRecognition r where r.id = :id and r.memberId = :memberId")
    Optional<MealPhoto> findPhotoByIdAndMemberId(
            @Param("id") Long id, @Param("memberId") Long memberId);

    /** Admin 공개 조회 전용. 인식에 성공한 사진 인식 여럿을 후보와 함께 읽는다. 모델 버전이 있으면 그 버전만 읽는다. 회원 조건이 없다. */
    @EntityGraph(attributePaths = "candidates")
    @Query(
            "select r from MealPhotoRecognition r"
                    + " where r.id in :ids and r.status = :status"
                    + " and (:modelVersion is null or r.model.version = :modelVersion)")
    List<MealPhotoRecognition> findRecognizedByIdIn(
            @Param("ids") Collection<Long> ids,
            @Param("modelVersion") String modelVersion,
            @Param("status") RecognitionStatus status);

    /** Admin 공개 조회 전용. 사진 인식 하나를 후보와 함께 읽는다. 회원 조건이 없다. */
    @EntityGraph(attributePaths = "candidates")
    @Query("select r from MealPhotoRecognition r where r.id = :id and r.status = :status")
    Optional<MealPhotoRecognition> findRecognizedById(
            @Param("id") Long id, @Param("status") RecognitionStatus status);

    /** Admin 공개 조회 전용. 인식에 성공한 사진 인식의 사진을 읽는다. 회원 조건이 없다. */
    @Query(
            "select r.photo from MealPhotoRecognition r"
                    + " where r.id = :id and r.status = :status")
    Optional<MealPhoto> findRecognizedPhotoById(
            @Param("id") Long id, @Param("status") RecognitionStatus status);

    /**
     * 탈퇴 처리 전용(REQ-NF-09, Q-NF-04). 그 회원의 사진 인식에서 회원 ID만 지운다. 식사로 이어졌는지, 인식에 성공했는지와 관계없이 모두다. 사진과
     * 후보는 그대로 남는다. 다시 실행하면 대상이 없다.
     *
     * @return 바꾼 사진 인식 수
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update MealPhotoRecognition r set r.memberId = null where r.memberId = :memberId")
    int clearMemberId(@Param("memberId") long memberId);
}
