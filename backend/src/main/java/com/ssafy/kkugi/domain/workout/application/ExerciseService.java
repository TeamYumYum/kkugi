package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ExerciseService {

    private final ExerciseRepository exerciseRepository;

    /**
     * 운동 목록 검색(REQ-WORKOUT-04). 검색어는 한국어·영어 이름의 일부이고, 대소문자와 앞뒤 공백을 무시한다.
     *
     * @param keyword 비어 있으면 조건 없음
     * @param bodyPart null이면 전체
     * @param page 0부터. 범위 검사는 presentation이 한다
     * @param size 페이지 크기
     */
    public Page<Exercise> search(String keyword, BodyPart bodyPart, int page, int size) {
        return exerciseRepository.search(
                bodyPart, toLikePattern(keyword), PageRequest.of(page, size));
    }

    /** %와 _를 와일드카드가 아니라 글자로 찾도록 이스케이프한다. 이스케이프 문자는 MySQL 문자열에서도 안전한 !를 쓴다. */
    private static String toLikePattern(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        String escaped =
                keyword.strip()
                        .toLowerCase(Locale.ROOT)
                        .replace("!", "!!")
                        .replace("%", "!%")
                        .replace("_", "!_");
        return "%" + escaped + "%";
    }
}
