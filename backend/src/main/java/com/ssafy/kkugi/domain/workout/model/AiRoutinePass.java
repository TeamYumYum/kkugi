package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/**
 * 회원이 가진 AI 루틴 추천 이용권 잔액(ADR-0038). 이 entity는 첫 지급 때 줄을 만들기만 한다. 더하기와 빼기는 {@link
 * AiRoutinePassRepository}의 UPDATE 한 번으로 한다. 읽고 고쳐 쓰면 동시에 쓴 이용권을 잃기 때문이다.
 */
@Entity
@Table(name = "ai_routine_pass")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiRoutinePass implements Persistable<Long> {

    @Id
    @Column(name = "member_id")
    private Long memberId;

    @Column(nullable = false)
    private int balance;

    @Transient private boolean stored;

    public static AiRoutinePass first(Long memberId, int balance) {
        if (memberId == null || memberId <= 0 || balance <= 0) {
            throw new IllegalArgumentException("이용권 값이 올바르지 않다");
        }
        AiRoutinePass pass = new AiRoutinePass();
        pass.memberId = memberId;
        pass.balance = balance;
        return pass;
    }

    @Override
    public Long getId() {
        return memberId;
    }

    /** 새 줄은 항상 INSERT한다. 동시에 첫 지급이 둘이면 기본 키가 한쪽을 막는다. */
    @Override
    public boolean isNew() {
        return !stored;
    }

    @PostLoad
    @PostPersist
    void markStored() {
        stored = true;
    }
}
