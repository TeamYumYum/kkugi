package com.ssafy.kkugi.domain.workout.model;

import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExerciseRepository extends JpaRepository<Exercise, Long> {

    /**
     * 제공 중인 운동을 한국어 이름순으로 찾는다. 조건이 null이면 그 조건을 쓰지 않는다.
     *
     * @param pattern 소문자로 바꾸고 {@code !}로 %·_·!를 이스케이프한 뒤 앞뒤에 %를 붙인 검색어
     */
    @Query(
            """
            select e from Exercise e
            where e.active = true
              and (:bodyPart is null or e.bodyPart = :bodyPart)
              and (:pattern is null
                   or lower(e.nameKo) like :pattern escape '!'
                   or lower(e.nameEn) like :pattern escape '!')
            order by e.nameKo asc, e.id asc
            """)
    Page<Exercise> search(
            @Param("bodyPart") BodyPart bodyPart,
            @Param("pattern") String pattern,
            Pageable pageable);

    /** 원본 번호로 운동을 찾는다. 꺼진 운동도 돌려준다. 추천 묶음의 종목을 운동 ID로 바꿀 때 쓴다(S15P31E101-489). */
    List<Exercise> findAllBySourceIdIn(Collection<String> sourceIds);

    /** 제공 중인 운동 전체를 ID순으로 읽는다. AI 루틴 추천의 후보다(S15P31E101-573). */
    List<Exercise> findAllByActiveTrueOrderByIdAsc();
}
