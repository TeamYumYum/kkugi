package com.ssafy.kkugi.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.Schedules;

// 플랜 S15P31E101-509 T7(리뷰 U2로 보강). 정기 작업과 서버 시작 작업은 서버 여러 대에서 한 번만 돌아야 하므로 잠금 이름을 반드시 가진다.
// 이름은 메서드마다 하나다. 시작 실행이 정기 실행과 이름을 같이 쓰면 최소 잠금이 정기 회차를 막는다(리뷰 U1).
// 키트가 관리하는 architecture/ 밖에 둔다(루트 AGENTS.md 4장).
class SchedulerLockRuleTest {

    private static final List<Method> JOBS = jobMethods();

    @Test
    void findsKnownJobs() {
        // 검사 대상이 비면 규칙이 아무것도 보지 않고 통과한다. 지금 정기 11곳, 시작 8곳이다(S15P31E101-545에서 주간 재조정 시작 실행이 정기 쪽으로
        // 옮겼다)
        assertThat(JOBS).hasSizeGreaterThanOrEqualTo(17);
    }

    @Test
    void everyJobHasNamedLock() {
        assertThat(JOBS)
                .allSatisfy(
                        method -> {
                            SchedulerLock lock = method.getAnnotation(SchedulerLock.class);
                            assertThat(lock)
                                    .as(describe(method) + "에 @SchedulerLock이 없다")
                                    .isNotNull();
                            assertThat(lock.name())
                                    .as(describe(method) + "의 잠금 이름이 비었다")
                                    .isNotBlank();
                        });
    }

    @Test
    void lockNamesAreUnique() {
        Map<String, List<String>> byName =
                JOBS.stream()
                        .filter(method -> method.isAnnotationPresent(SchedulerLock.class))
                        .collect(
                                Collectors.groupingBy(
                                        method -> method.getAnnotation(SchedulerLock.class).name(),
                                        Collectors.mapping(
                                                SchedulerLockRuleTest::describe,
                                                Collectors.toList())));

        assertThat(byName).allSatisfy((name, methods) -> assertThat(methods).as(name).hasSize(1));
    }

    private static List<Method> jobMethods() {
        List<Method> jobs = new ArrayList<>();
        for (JavaClass type :
                new ClassFileImporter()
                        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                        .importPackages("com.ssafy.kkugi")) {
            Class<?> clazz = type.reflect();
            boolean runner =
                    !clazz.isInterface()
                            && !Modifier.isAbstract(clazz.getModifiers())
                            && (ApplicationRunner.class.isAssignableFrom(clazz)
                                    || CommandLineRunner.class.isAssignableFrom(clazz));
            for (Method method : clazz.getDeclaredMethods()) {
                if (method.isSynthetic() || method.isBridge()) {
                    continue;
                }
                if (isScheduled(method)
                        || isStartupListener(method)
                        || (runner && method.getName().equals("run"))) {
                    jobs.add(method);
                }
            }
        }
        return jobs;
    }

    private static boolean isScheduled(Method method) {
        return method.isAnnotationPresent(Scheduled.class)
                || method.isAnnotationPresent(Schedules.class);
    }

    private static boolean isStartupListener(Method method) {
        EventListener listener =
                AnnotatedElementUtils.findMergedAnnotation(method, EventListener.class);
        if (listener == null) {
            return false;
        }
        if (listener.classes().length > 0) {
            return Arrays.asList(listener.classes()).contains(ApplicationReadyEvent.class);
        }
        // 이벤트 종류를 인자 타입으로 정한 리스너. on(ApplicationReadyEvent event)
        return method.getParameterCount() == 1
                && method.getParameterTypes()[0] == ApplicationReadyEvent.class;
    }

    private static String describe(Method method) {
        return method.getDeclaringClass().getSimpleName() + "." + method.getName();
    }
}
