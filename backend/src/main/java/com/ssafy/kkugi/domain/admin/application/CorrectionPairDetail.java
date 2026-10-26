package com.ssafy.kkugi.domain.admin.application;

import com.ssafy.kkugi.domain.admin.model.CorrectionReview;
import com.ssafy.kkugi.domain.meal.application.CorrectionPairView;

/**
 * 검수 상세(REQ-ADMIN-04). Meal이 조립한 쌍과 이 컨텍스트의 검수 결과다.
 *
 * @param review 검수 결과. 아직 검수하지 않았으면 null
 */
public record CorrectionPairDetail(CorrectionPairView pair, CorrectionReview review) {}
