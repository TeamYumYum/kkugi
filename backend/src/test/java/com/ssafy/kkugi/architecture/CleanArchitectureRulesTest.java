package com.ssafy.kkugi.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

@AnalyzeClasses(packages = "com.ssafy.kkugi", importOptions = DoNotIncludeTests.class)
class CleanArchitectureRulesTest {
    private static final String APPLICATION = "..domain.*.application..";
    private static final String MODEL = "..domain.*.model..";
    private static final String PRESENTATION = "..domain.*.presentation..";
    private static final String TRANSACTIONAL =
            "org.springframework.transaction.annotation.Transactional";
    private static final String JAKARTA_TRANSACTIONAL = "jakarta.transaction.Transactional";
    private static final String EVENT_PUBLISHER =
            "org.springframework.context.ApplicationEventPublisher";

    @ArchTest static final ArchRule TRANSACTIONAL_IN_APPLICATION = transactionalInApplication();
    @ArchTest static final ArchRule EVENT_PUBLISHER_IN_APPLICATION = eventPublisherInApplication();
    @ArchTest static final ArchRule CORE_NO_HTTP_TYPES = coreNoHttpTypes();

    @ArchTest
    static final ArchRule APPLICATION_NO_COMMON_INFRASTRUCTURE =
            applicationNoCommonInfrastructure();

    @ArchTest static final ArchRule PRESENTATION_NO_ENTITY_RETURN = presentationNoEntityReturn();
    @ArchTest static final ArchRule NO_APPLICATION_CYCLE = noApplicationCycle();

    private static ArchRule transactionalInApplication() {
        ArchRule classes =
                noClasses()
                        .that()
                        .resideOutsideOfPackage(APPLICATION)
                        .should()
                        .beAnnotatedWith(TRANSACTIONAL)
                        .orShould()
                        .beAnnotatedWith(JAKARTA_TRANSACTIONAL);
        ArchRule methods =
                noMethods()
                        .that()
                        .areDeclaredInClassesThat()
                        .resideOutsideOfPackage(APPLICATION)
                        .should()
                        .beAnnotatedWith(TRANSACTIONAL)
                        .orShould()
                        .beAnnotatedWith(JAKARTA_TRANSACTIONAL);
        return CompositeArchRule.of(classes)
                .and(methods)
                .because("트랜잭션 경계는 application 유스케이스가 소유한다")
                .allowEmptyShould(true);
    }

    private static ArchRule eventPublisherInApplication() {
        return noClasses()
                .that()
                .resideOutsideOfPackage(APPLICATION)
                .should()
                .dependOnClassesThat()
                .haveFullyQualifiedName(EVENT_PUBLISHER)
                .because("도메인 이벤트는 application 유스케이스가 발행한다")
                .allowEmptyShould(true);
    }

    private static ArchRule coreNoHttpTypes() {
        return noClasses()
                .that()
                .resideInAnyPackage(APPLICATION, MODEL)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "jakarta.servlet..",
                        "org.springframework.web..",
                        "org.springframework.http..",
                        "com.ssafy.kkugi.global.response..")
                .because("model과 application은 HTTP 표현을 알지 않는다")
                .allowEmptyShould(true);
    }

    private static ArchRule applicationNoCommonInfrastructure() {
        return noClasses()
                .that()
                .resideInAPackage(APPLICATION)
                .should()
                .dependOnClassesThat()
                .resideInAPackage("com.ssafy.kkugi.infrastructure..")
                .because("application은 공통 인프라 구현 대신 자기 포트를 사용한다")
                .allowEmptyShould(true);
    }

    private static ArchRule presentationNoEntityReturn() {
        return methods()
                .that()
                .areDeclaredInClassesThat()
                .resideInAPackage(PRESENTATION)
                .and()
                .arePublic()
                .should(notReturnEntities())
                .because("presentation은 JPA 엔티티 대신 응답 DTO를 반환한다")
                .allowEmptyShould(true);
    }

    private static ArchRule noApplicationCycle() {
        return slices().matching("com.ssafy.kkugi.domain.(*).application..")
                .should()
                .beFreeOfCycles()
                .because("컨텍스트의 application 순환은 경계를 다시 검토한다")
                .allowEmptyShould(true);
    }

    private static ArchCondition<JavaMethod> notReturnEntities() {
        return new ArchCondition<>("not return @Entity types") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                for (JavaClass type : method.getReturnType().getAllInvolvedRawTypes()) {
                    if (type.isAnnotatedWith("jakarta.persistence.Entity")) {
                        events.add(
                                SimpleConditionEvent.violated(
                                        method,
                                        method.getFullName() + " returns " + type.getName()));
                    }
                }
            }
        };
    }
}
