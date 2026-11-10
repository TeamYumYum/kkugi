package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** 별도 일회용 MySQL에 적용한 마이그레이션과 엔티티를 대조한다. 연결 값은 실행 시 받는다. */
@EnabledIfEnvironmentVariable(named = "KKUGI_REFRESH_MYSQL_URL", matches = ".+")
class LastMealRefreshPageMySqlTest {
    @Test
    void migrationMatchesEntitiesAndPersistsPagesWithUniqueKeyAndForeignKey() throws Exception {
        String url = System.getenv("KKUGI_REFRESH_MYSQL_URL");
        String password =
                Optional.ofNullable(System.getenv("KKUGI_REFRESH_MYSQL_PASSWORD")).orElse("");
        try (var c = DriverManager.getConnection(url, "root", password)) {
            for (String file :
                    List.of(
                            "V202611031300__coaching_create_last_meal_recommendation.sql",
                            "V202611041200__coaching_create_last_meal_refresh_page.sql",
                            "V202611091500__coaching_create_last_meal_recommendation_item.sql")) {
                String sql =
                        Files.readString(Path.of("src/main/resources/db/migration", file))
                                .replaceAll("(?m)^--.*$", "");
                for (String statement : sql.split(";"))
                    if (!statement.isBlank())
                        try (var st = c.createStatement()) {
                            st.execute(statement);
                        }
            }
            try (var st = c.createStatement();
                    var rs =
                            st.executeQuery(
                                    "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='last_meal_refresh_page' AND is_nullable='YES'")) {
                rs.next();
                assertThat(rs.getInt(1)).isEqualTo(3);
            }
            try (var st = c.createStatement();
                    var rs =
                            st.executeQuery(
                                    "SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE() AND constraint_name='fk_last_meal_refresh_page_last_meal_recommendation'")) {
                rs.next();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }
        }
        var cfg =
                new Configuration()
                        .addAnnotatedClass(LastMealRecommendation.class)
                        .addAnnotatedClass(LastMealRefreshPage.class)
                        .addAnnotatedClass(LastMealRecommendationItem.class);
        cfg.setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.connection.username", "root")
                .setProperty("hibernate.connection.password", password)
                .setProperty("hibernate.hbm2ddl.auto", "validate");
        try (var factory = cfg.buildSessionFactory()) {
            var basis =
                    new LastMealBasis(
                            new java.math.BigDecimal("2000"),
                            new MacroRatio(
                                    new java.math.BigDecimal("40"),
                                    new java.math.BigDecimal("30"),
                                    new java.math.BigDecimal("30")),
                            1600,
                            java.math.BigDecimal.ZERO,
                            java.math.BigDecimal.ZERO,
                            java.math.BigDecimal.ZERO);
            var item =
                    new LastMealItem(
                            10L,
                            "음식",
                            100,
                            new java.math.BigDecimal("200"),
                            java.math.BigDecimal.ZERO,
                            java.math.BigDecimal.ZERO,
                            java.math.BigDecimal.ZERO,
                            "영양을 채워요.");
            Long id;
            try (var session = factory.openSession()) {
                var tx = session.beginTransaction();
                var r =
                        LastMealRecommendation.recommended(
                                513001L, LocalDate.of(2026, 11, 4), basis, item);
                session.persist(r);
                session.flush();
                id = r.getId();
                var now = LocalDateTime.of(2026, 11, 4, 18, 0, 0, 123456000);
                r.requestRefresh(now, 2, Duration.ofMinutes(2));
                r.finishRefresh(
                        now, LastMealRefreshResult.SUGGESTED, now, java.time.Duration.ofMinutes(2));
                session.persist(new LastMealRefreshPage(id, 1, basis, item));
                session.persist(new LastMealRecommendationItem(id, 0, 0, item));
                session.persist(new LastMealRecommendationItem(id, 1, 0, item.withCount(2)));
                tx.commit();
            }
            try (var session = factory.openSession()) {
                var r = session.find(LastMealRecommendation.class, id);
                assertThat(r.getRefreshCount()).isEqualTo(1);
                assertThat(r.getLastRefreshResult()).isEqualTo(LastMealRefreshResult.SUGGESTED);
                var page =
                        session.createQuery(
                                        "from LastMealRefreshPage where recommendationId=:id",
                                        LastMealRefreshPage.class)
                                .setParameter("id", id)
                                .getSingleResult();
                assertThat(page.getBasis().getIntakeKcal()).isEqualTo(1600);
                assertThat(page.getItem().getFoodName()).isEqualTo("음식");
                assertThat(page.getCreatedAt()).isNotNull();
                var items =
                        session.createQuery(
                                        "from LastMealRecommendationItem where recommendationId=:id order by refreshNo, seq",
                                        LastMealRecommendationItem.class)
                                .setParameter("id", id)
                                .list();
                assertThat(items).hasSize(2);
                assertThat(items.get(1).getCount()).isEqualTo(2);
            }
            try (var session = factory.openSession()) {
                var tx = session.beginTransaction();
                assertThatThrownBy(
                                () -> {
                                    session.persist(new LastMealRecommendationItem(id, 0, 0, item));
                                    session.flush();
                                })
                        .isInstanceOf(org.hibernate.exception.ConstraintViolationException.class);
                tx.rollback();
            }
            try (var session = factory.openSession()) {
                var tx = session.beginTransaction();
                assertThatThrownBy(
                                () -> {
                                    session.persist(
                                            new LastMealRecommendationItem(
                                                    Long.MAX_VALUE, 0, 0, item));
                                    session.flush();
                                })
                        .isInstanceOf(org.hibernate.exception.ConstraintViolationException.class);
                tx.rollback();
            }
            try (var session = factory.openSession()) {
                var tx = session.beginTransaction();
                assertThatThrownBy(
                                () -> {
                                    session.persist(new LastMealRefreshPage(id, 1, basis, item));
                                    session.flush();
                                })
                        .isInstanceOf(org.hibernate.exception.ConstraintViolationException.class);
                tx.rollback();
            }
            try (var session = factory.openSession()) {
                var tx = session.beginTransaction();
                session.createMutationQuery(
                                "delete from LastMealRecommendationItem where recommendationId=:id")
                        .setParameter("id", id)
                        .executeUpdate();
                session.createMutationQuery(
                                "delete from LastMealRefreshPage where recommendationId=:id")
                        .setParameter("id", id)
                        .executeUpdate();
                session.createMutationQuery("delete from LastMealRecommendation where id=:id")
                        .setParameter("id", id)
                        .executeUpdate();
                tx.commit();
                assertThat(
                                session.createQuery(
                                                "from LastMealRefreshPage",
                                                LastMealRefreshPage.class)
                                        .list())
                        .isEmpty();
            }
        }
    }
}
