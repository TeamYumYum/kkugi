package com.ssafy.kkugi.domain.meal.model;

import java.util.List;
import java.util.Objects;

/**
 * 사진 식사가 가리킬 사진 인식(모델 3장). 조율하는 쪽이 사진 인식을 읽어 식사 기록에 넘기고, 식사 기록이 회원과 항목의 (영역, 후보 순번)을 확인한다. 저장, 재시도,
 * 수정마다 사진 인식에서 다시 읽는다(S15P31E101-660 플랜 Q2 안 A).
 *
 * @param recognitionId 사진 인식 ID
 * @param memberId 사진 인식을 만든 회원
 * @param regionCandidateCounts 영역 번호 차례의 영역별 후보 수. 인식에 실패했으면 비어 있다
 */
public record MealPhotoReference(
        long recognitionId, long memberId, List<Integer> regionCandidateCounts) {

    public MealPhotoReference {
        regionCandidateCounts = List.copyOf(regionCandidateCounts);
    }

    public static MealPhotoReference of(MealPhotoRecognition recognition) {
        Objects.requireNonNull(recognition, "recognition");
        return new MealPhotoReference(
                recognition.getId(),
                recognition.getMemberId(),
                recognition.getRegions().stream().map(r -> r.candidates().size()).toList());
    }

    /** 사진 인식에 그 영역의 그 순위 후보가 있는지. */
    public boolean hasCandidate(int regionNo, int rank) {
        return regionNo >= 1
                && regionNo <= regionCandidateCounts.size()
                && rank >= 1
                && rank <= regionCandidateCounts.get(regionNo - 1);
    }

    /** 모든 영역의 후보 수 합. 식사의 {@code photo_candidate_count}를 지우기 전까지 채운다(S15P31E101-661에서 정한다). */
    public int candidateCount() {
        return regionCandidateCounts.stream().mapToInt(Integer::intValue).sum();
    }
}
