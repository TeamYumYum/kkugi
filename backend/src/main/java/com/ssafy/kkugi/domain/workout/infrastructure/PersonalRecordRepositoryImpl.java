package com.ssafy.kkugi.domain.workout.infrastructure;

import com.ssafy.kkugi.domain.workout.model.PersonalRecord;
import com.ssafy.kkugi.domain.workout.model.PersonalRecordJudge;
import com.ssafy.kkugi.domain.workout.model.PersonalRecordRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Spring Data 저장소 조각. JPA와 같은 연결에서 JDBC로 중복 키만 처리한다. */
@Component("personalRecordRepositoryImpl")
public class PersonalRecordRepositoryImpl implements PersonalRecordRepository {
    private final JdbcTemplate jdbc;

    public PersonalRecordRepositoryImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<PersonalRecordJudge.Best> findHighestWeights(
            long memberId, List<PersonalRecordJudge.Key> keys) {
        if (keys.isEmpty()) {
            return List.of();
        }
        var arguments = new ArrayList<Object>();
        arguments.add(memberId);
        var conditions = new ArrayList<String>();
        for (var key : keys) {
            conditions.add("(exercise_id = ? and reps = ?)");
            arguments.add(key.exerciseId());
            arguments.add(key.reps());
        }
        // 읽은 값으로 판정해 넣을 때까지 다른 저장이 끼어들면 안 된다. 같은 조합을 먼저 잠근다.
        // 행이 없어도 유일 인덱스의 빈 구간이 잠겨 다른 트랜잭션의 삽입을 막는다(리뷰 R1 F2 · R2 F1).
        // 집계와 함께 걸면 임시 테이블을 거쳐 잠금이 풀릴 수 있어 잠금 조회를 따로 둔다.
        jdbc.query(
                "select id from personal_record"
                        + " where member_id = ? and ("
                        + String.join(" or ", conditions)
                        + ")"
                        + " for update",
                (rs, row) -> rs.getLong("id"),
                arguments.toArray());
        return jdbc.query(
                "select exercise_id, reps, max(weight_kg) as weight_kg from personal_record"
                        + " where member_id = ? and ("
                        + String.join(" or ", conditions)
                        + ")"
                        + " group by exercise_id, reps",
                (rs, row) ->
                        new PersonalRecordJudge.Best(
                                new PersonalRecordJudge.Key(
                                        rs.getLong("exercise_id"), rs.getInt("reps")),
                                rs.getBigDecimal("weight_kg")),
                arguments.toArray());
    }

    @Override
    public int deleteAllOwnedBy(long memberId) {
        return jdbc.update("delete from personal_record where member_id = ?", memberId);
    }

    @Override
    public boolean insertPersonalRecordIfAbsent(
            long memberId,
            long sessionId,
            PersonalRecordJudge.Candidate candidate,
            PersonalRecord.Kind kind) {
        try {
            jdbc.update(
                    "insert into personal_record"
                            + " (member_id, exercise_id, reps, weight_kg, kind, session_id, achieved_at, created_at)"
                            + " values (?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP(6))",
                    memberId,
                    candidate.key().exerciseId(),
                    candidate.key().reps(),
                    candidate.weightKg(),
                    kind.name(),
                    sessionId,
                    candidate.achievedAt());
            return true;
        } catch (DuplicateKeyException duplicate) {
            // JDBC의 중복 키 실패는 JPA 트랜잭션을 rollback-only로 표시하지 않는다.
            return false;
        }
    }
}
