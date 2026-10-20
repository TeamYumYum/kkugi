package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeightKg;
import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 체중 기록(REQ-COACH-10, Q-COACH-15). 회원·날짜당 하나이고 같은 날 다시 기록하면 그날 체중이 바뀐다. */
@Slf4j
@Service
public class WeightRecordService {

    /** 제품의 하루는 한국 시간이다(REQ-NF-06). 앱의 인증용 Clock 빈은 UTC라 쓰지 않는다. */
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final WeightRecordWriter writer;
    private final WeightRecordRepository repository;
    private final Clock clock;

    @Autowired
    public WeightRecordService(WeightRecordWriter writer, WeightRecordRepository repository) {
        this(writer, repository, Clock.system(SEOUL));
    }

    WeightRecordService(WeightRecordWriter writer, WeightRecordRepository repository, Clock clock) {
        this.writer = writer;
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * 그날 체중을 기록한다. 없으면 만들고 있으면 체중을 바꾼다. 트랜잭션은 {@link WeightRecordWriter}에만 있다. 같은 날 동시 요청으로 유일 제약에
     * 걸리면 새 트랜잭션으로 한 번 다시 쓴다. 바깥 트랜잭션 안에서 부르면 다시 쓰기가 같은 트랜잭션에 묶여 실패하므로, 트랜잭션 밖에서만 부른다.
     */
    public WeightRecordResult record(long memberId, LocalDate recordedOn, BigDecimal weightKg) {
        WeightKg weight = WeightKg.of(weightKg);
        LocalDate today = LocalDate.now(clock);
        WeightRecord.checkRecordedOn(recordedOn, today);
        try {
            return writer.upsert(memberId, recordedOn, weight, today);
        } catch (DataIntegrityViolationException e) {
            log.info("같은 날 체중 기록 경합으로 다시 쓴다. recordedOn={}", recordedOn, e);
            return writer.upsert(memberId, recordedOn, weight, today);
        }
    }

    /** 기간 안의 자기 기록을 날짜 오름차순으로. 기간 검사는 presentation이 한다. */
    @Transactional(readOnly = true)
    public List<WeightRecord> list(long memberId, LocalDate from, LocalDate to) {
        return repository.findByMemberIdAndRecordedOnBetweenOrderByRecordedOnAsc(
                memberId, from, to);
    }
}
