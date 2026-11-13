package com.ssafy.kkugi.domain.meal.model;

import java.util.List;

/**
 * 인식 영역 하나(모델 1.1, S15P31E101-660). 사진에서 음식 하나가 있는 곳과, 그 음식이 무엇인지에 대한 대안 후보 1~3개다. 후보는 신뢰도가 높은 순서이며
 * 순위 1이 가장 그럴듯하다.
 *
 * <p>사진 전체를 영역 1 하나로 인식하면 상자가 없고, 탐지하면 영역마다 상자가 있다(S15P31E101-661). 사진 인식 애그리거트가 후보 행으로 나눠 보관하고, 읽을
 * 때 다시 영역으로 묶는다.
 *
 * @param regionNo 영역 번호. 1부터 빠짐없이 이어진다
 * @param box 영역의 상자. 사진 전체면 없다
 * @param candidates 이 영역의 대안 후보. 순위 차례다
 */
public record RecognitionRegion(
        int regionNo, RegionBox box, List<RecognitionCandidate> candidates) {

    /** 사진 전체 영역. */
    public static final int WHOLE_PHOTO = 1;

    public RecognitionRegion {
        candidates = List.copyOf(candidates);
    }

    /** 사진 전체를 한 음식으로 인식한 영역(1단계). */
    public static RecognitionRegion wholePhoto(List<RecognitionCandidate> candidates) {
        return new RecognitionRegion(WHOLE_PHOTO, null, candidates);
    }

    /**
     * 저장된 후보 행을 한 영역으로 묶는다. 상자는 영역의 값이라 행마다 같아야 한다.
     *
     * @throws IllegalArgumentException 행의 상자가 서로 다르면
     */
    static RecognitionRegion ofRows(int regionNo, List<RecognitionCandidate> rows) {
        RegionBox box = rows.getFirst().getBox();
        for (RecognitionCandidate row : rows) {
            if (!java.util.Objects.equals(box, row.getBox())) {
                throw new IllegalArgumentException("한 영역의 후보 행은 상자가 같아야 한다");
            }
        }
        return new RecognitionRegion(regionNo, box, rows);
    }

    /** 순위 1 후보. 회원이 바꾸지 않으면 이 음식으로 기록된다. */
    public RecognitionCandidate top() {
        return candidates.getFirst();
    }

    /** 그 순위의 후보가 있는지. */
    public boolean hasRank(int rank) {
        return rank >= 1 && rank <= candidates.size();
    }
}
