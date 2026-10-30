package com.ssafy.kkugi.domain.admin.application;

import com.ssafy.kkugi.domain.admin.model.ReviewDecision;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 관리자 일괄 승인(REQ-ADMIN-06, docs/design/models/admin.md 1.1). 쌍마다 단건 검수로 승인하고, 이미 검수했거나 검수 대상이 아닌 쌍은
 * 건너뛴다. ADMIN 역할과 건수 상한(Q-ADMIN-06)은 컨트롤러가 확인한다.
 *
 * <p>트랜잭션을 두지 않는다. 쌍마다 단건 검수의 트랜잭션이 따로 커밋해야, 유일 키에 막힌 쌍이 앞서 승인한 쌍까지 되돌리지 않는다.
 */
@Service
@RequiredArgsConstructor
public class CorrectionBulkApproveService {

    private final CorrectionReviewCommandService reviewService;

    /**
     * 목록의 쌍을 순서대로 승인한다. 같은 ID가 다시 나오면 이미 검수한 쌍이므로 건너뛴다. 그래서 승인 건수와 건너뛴 건수의 합은 목록 길이다.
     *
     * @throws BusinessException 건너뛰는 경우({@code ADMIN_ALREADY_REVIEWED}, {@code NOT_FOUND}) 밖의 실패.
     *     앞서 승인한 쌍은 남는다
     */
    public Result approve(List<Long> photoRecognitionIds, long reviewerId) {
        int approved = 0;
        for (long id : photoRecognitionIds) {
            try {
                reviewService.review(id, reviewerId, ReviewDecision.APPROVED, null);
                approved++;
            } catch (BusinessException e) {
                if (e.getErrorCode() != ErrorCode.ADMIN_ALREADY_REVIEWED
                        && e.getErrorCode() != ErrorCode.NOT_FOUND) {
                    throw e;
                }
            }
        }
        return new Result(approved, photoRecognitionIds.size() - approved);
    }

    /**
     * @param approvedCount 이번에 승인한 쌍의 수
     * @param skippedCount 이미 검수했거나 검수 대상이 아니어서 건너뛴 쌍의 수
     */
    public record Result(int approvedCount, int skippedCount) {}
}
