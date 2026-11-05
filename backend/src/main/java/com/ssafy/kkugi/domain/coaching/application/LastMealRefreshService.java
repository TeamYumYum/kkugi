package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.LastMealRefreshResult;
import com.ssafy.kkugi.global.properties.LastMealConfig;
import java.time.LocalDate;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.*;

/** 요청 커밋 뒤 전용 실행기에 작업을 넣는다(S15P31E101-513 D5·D8). */
@Service
public class LastMealRefreshService {
    private final LastMealRefreshWriter writer;
    private final LastMealRefreshWorker worker;
    private final Executor executor;
    private final LastMealRecommendationQueryService queries;

    public LastMealRefreshService(
            LastMealRefreshWriter writer,
            LastMealRefreshWorker worker,
            @Qualifier(LastMealConfig.REFRESH_EXECUTOR) Executor executor,
            LastMealRecommendationQueryService queries) {
        this.writer = writer;
        this.worker = worker;
        this.executor = executor;
        this.queries = queries;
    }

    /** 접수 직후 상태를 반환하고 실행기 거절 시 정리한 상태를 다시 조회한다(S15P31E101-513 D5). */
    public LastMealView refresh(long memberId, LocalDate date) {
        var accepted = writer.request(memberId, date);
        // 요청 트랜잭션의 커밋 뒤에만 작업을 넣는다.
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            submit(accepted.request());
                        }
                    });
        } else if (!submit(accepted.request())) return queries.get(memberId, date);
        return accepted.view();
    }

    private boolean submit(LastMealRefreshWriter.Request request) {
        try {
            executor.execute(() -> worker.run(request));
            return true;
        } catch (RejectedExecutionException e) {
            writer.finish(request, LastMealRefreshResult.AI_FAILED, null, null);
            return false;
        }
    }
}
