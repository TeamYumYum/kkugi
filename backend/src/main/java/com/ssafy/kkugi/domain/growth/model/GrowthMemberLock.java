package com.ssafy.kkugi.domain.growth.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/**
 * Growth 회원별 처리 잠금 행(ERD 6장 {@code growth_member_lock}, 플랜 S15P31E101-225 설계 9·10). 회원당 하나다.
 *
 * <p>이 행은 업무 상태를 담지 않는다. 오로지 잠글 대상을 만들어 두려고 존재한다. 성장 시작·하루 판정 반영·주간 판정 반영이 같은 회원에게 동시에 들어올 때 이 행을
 * 먼저 잠가 회원별로 순서를 맞춘다.
 *
 * <p>{@link GrowthRecord}의 낙관적 잠금만으로는 부족하다. 그것은 성장 기록이 <b>있을 때</b>의 동시 갱신만 막는다. 성장을 시작하는 쪽과 판정을
 * 반영하는 쪽이 겹치면 아직 잠글 행이 없어서, 시작하는 쪽이 읽은 판정 이력에 상대가 막 커밋한 결과가 빠질 수 있다(W17).
 *
 * <p>다른 도메인의 테이블을 잠금용으로 쓰지 않는다. 이 테이블은 Growth 소유다.
 */
@Entity
@Table(
        name = "growth_member_lock",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_growth_member_lock_member_id",
                        columnNames = {"member_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GrowthMemberLock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    /** 만든 시각. 값이 바뀌지 않으므로 {@code updated_at}을 두지 않는다(스키마 규칙 3장). */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static GrowthMemberLock forMember(Long memberId) {
        GrowthMemberLock lock = new GrowthMemberLock();
        lock.memberId = memberId;
        return lock;
    }
}
