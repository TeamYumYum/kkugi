package com.ssafy.kkugi.domain.workout.infrastructure;

import com.ssafy.kkugi.domain.workout.model.CurrentPersonalRecord;
import com.ssafy.kkugi.domain.workout.model.PersonalRecord;
import com.ssafy.kkugi.domain.workout.model.PersonalRecordJudge;
import com.ssafy.kkugi.domain.workout.model.PersonalRecordRepository;
import com.ssafy.kkugi.domain.workout.model.SessionNewRecord;
import java.util.ArrayList;
import java.util.Collections;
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

    /**
     * 횟수마다 최대 무게 한 줄을 읽는다. 화면 조회라 회원 잠금 없이 읽는다.
     *
     * <p>{@code kind}로 거르지 않는다. 기준선도 그 횟수에서 가장 무거우면 현재 PR이기 때문이다. 유일 제약이 {@code (member_id,
     * exercise_id, reps, weight_kg)}라 횟수마다 최대 무게 행은 하나다.
     */
    @Override
    public List<CurrentPersonalRecord> findCurrentRecords(long memberId, long exerciseId) {
        return jdbc.query(
                "select p.reps, p.weight_kg, p.kind, p.achieved_at, p.session_id from personal_record p"
                        + " join (select reps, max(weight_kg) as weight_kg from personal_record"
                        + "       where member_id = ? and exercise_id = ? group by reps) best"
                        + "   on best.reps = p.reps and best.weight_kg = p.weight_kg"
                        + " where p.member_id = ? and p.exercise_id = ?"
                        + " order by p.reps",
                (rs, row) ->
                        new CurrentPersonalRecord(
                                rs.getInt("reps"),
                                rs.getBigDecimal("weight_kg"),
                                PersonalRecord.Kind.valueOf(rs.getString("kind")),
                                rs.getTimestamp("achieved_at").toLocalDateTime(),
                                rs.getLong("session_id")),
                memberId,
                exerciseId,
                memberId,
                exerciseId);
    }

    /** 기준선은 PR이 아니므로 {@code kind='RECORD'}만 센다(Q-GROWTH-07). 종목과 반복 횟수는 가리지 않는다. */
    @Override
    public long countRecordsOwnedBy(long memberId) {
        Long count =
                jdbc.queryForObject(
                        "select count(*) from personal_record"
                                + " where member_id = ? and kind = ?",
                        Long.class,
                        memberId,
                        PersonalRecord.Kind.RECORD.name());
        return count == null ? 0L : count;
    }

    @Override
    public List<SessionNewRecord> findRecordsOfSessions(long memberId, List<Long> sessionIds) {
        if (sessionIds.isEmpty()) {
            return List.of();
        }
        var arguments = new ArrayList<Object>();
        arguments.add(memberId);
        arguments.add(PersonalRecord.Kind.RECORD.name());
        arguments.addAll(sessionIds);
        String placeholders = String.join(", ", Collections.nCopies(sessionIds.size(), "?"));
        return jdbc.query(
                "select session_id, exercise_id, reps, weight_kg from personal_record"
                        + " where member_id = ? and kind = ? and session_id in ("
                        + placeholders
                        + ")",
                (rs, row) ->
                        new SessionNewRecord(
                                rs.getLong("session_id"),
                                rs.getLong("exercise_id"),
                                rs.getInt("reps"),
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
