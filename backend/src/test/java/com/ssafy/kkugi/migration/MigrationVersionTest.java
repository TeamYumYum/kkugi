package com.ssafy.kkugi.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

// S15P31E101-310 플랜 T1·T2. H2 테스트는 Flyway를 끄므로, 같은 버전의 마이그레이션이 둘이면 배포에서야 서버가 뜨지 않는다.
// 클래스패스의 마이그레이션 파일 이름만 읽어 빌드 단계에서 막는다.
class MigrationVersionTest {

    private static final Pattern NAME = Pattern.compile("V(\\d+)__\\w+\\.sql");

    /** 버전 없이 내용이 바뀔 때마다 다시 실행되는 반복 마이그레이션(Flyway `R__`). 버전 비교에서 뺀다. */
    private static final Pattern REPEATABLE = Pattern.compile("R__\\w+\\.sql");

    @Test
    void 마이그레이션_버전은_서로_다르다() throws IOException {
        Map<String, List<String>> byVersion =
                migrationFileNames().stream()
                        .filter(name -> NAME.matcher(name).matches())
                        .collect(Collectors.groupingBy(MigrationVersionTest::version));

        Map<String, List<String>> duplicated =
                byVersion.entrySet().stream()
                        .filter(entry -> entry.getValue().size() > 1)
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

        assertThat(duplicated).as("같은 버전의 마이그레이션이 있다. 아직 적용되지 않은 쪽의 버전을 뒤로 옮긴다").isEmpty();
    }

    @Test
    void 파일_이름은_버전과_설명으로_되어_있다() throws IOException {
        List<String> names = migrationFileNames();

        assertThat(names).isNotEmpty();
        assertThat(names)
                .allMatch(
                        name -> NAME.matcher(name).matches() || REPEATABLE.matcher(name).matches(),
                        "V<숫자>__<설명>.sql 또는 R__<설명>.sql");
    }

    private static List<String> migrationFileNames() throws IOException {
        Resource[] resources =
                new PathMatchingResourcePatternResolver()
                        .getResources("classpath*:db/migration/**/*.sql");
        return Arrays.stream(resources)
                .map(Resource::getFilename)
                .filter(Objects::nonNull)
                .sorted()
                .toList();
    }

    private static String version(String name) {
        Matcher matcher = NAME.matcher(name);
        matcher.matches();
        return matcher.group(1);
    }
}
