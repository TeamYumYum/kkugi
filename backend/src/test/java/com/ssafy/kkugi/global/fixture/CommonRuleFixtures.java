package com.ssafy.kkugi.global.fixture;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

public class CommonRuleFixtures {
    @Transactional
    public static class TransactionalConfiguration {}

    public static class Publisher {
        ApplicationEventPublisher publisher;
    }
}
