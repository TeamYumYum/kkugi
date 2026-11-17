package com.ssafy.kkugi.domain.admin.application;

import com.ssafy.kkugi.domain.meal.application.CorrectionPairView;
import java.time.LocalDateTime;

/**
 * 관리자가 승인한 쌍 하나(REQ-ADMIN-09, S15P31E101-744). 학습 데이터셋을 만드는 입력이다.
 *
 * @param approvedAt 승인한 시각(한국 시간)
 */
public record ApprovedCorrectionPair(CorrectionPairView pair, LocalDateTime approvedAt) {}
