package com.ssafy.kkugi.domain.admin.model;

/** 검수한 쌍의 사진 인식 ID와 판정. 검수 현황에서 판정별 건수를 세는 데 쓴다(REQ-ADMIN-08). */
public record ReviewedDecision(Long photoRecognitionId, ReviewDecision decision) {}
