package com.ssafy.kkugi.domain.member.model;

/** 회원 상태({@code member.status}, ERD 2장). 탈퇴(REQ-MEMBER-10, MVP3)가 {@code DEACTIVATED}로 바꾼다. */
public enum MemberStatus {
    ACTIVE,
    DEACTIVATED
}
