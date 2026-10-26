package com.ssafy.kkugi.domain.admin.model;

/**
 * 반려 사유(docs/design/models/admin.md 1.2, Q-ADMIN-04). 네 가지 가운데 하나를 고르며 직접 적는 글은 받지 않는다. 사유를 집계할 수
 * 있고, 글에 개인정보가 들어갈 여지가 없다.
 */
public enum RejectReason {
    /** 사진 불량. */
    PHOTO_UNUSABLE,
    /** 확정값 오류. 회원이 저장한 값이 틀렸다. */
    WRONG_VALUE,
    /** 음식 아님. */
    NOT_FOOD,
    /** 기타. */
    OTHER
}
