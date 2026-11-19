package com.ssafy.kkugi.global.event;

import org.springframework.data.jpa.repository.JpaRepository;

/** 발행 기록 저장소(S15P31E101-792 플랜 D6). */
interface EventPublicationRepository extends JpaRepository<EventPublication, Long> {}
