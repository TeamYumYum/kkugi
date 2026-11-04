package com.ssafy.kkugi.domain.workout.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ExerciseCatalogSeedTest {
    private static final Path SEED =
            Path.of("src/main/resources/db/migration/R__workout_exercise_seed.sql");

    @Test
    void 제공_종목_ID와_기존_메타데이터를_보존한다() throws IOException {
        Map<String, List<String>> actual = seedRows();
        Map<String, List<String>> baseline = csv("exercise-catalog-baseline.csv");
        assertThat(actual).hasSize(267).containsOnlyKeys(baseline.keySet());
        baseline.forEach(
                (id, values) -> assertThat(actual.get(id).subList(0, 5)).as(id).isEqualTo(values));
    }

    // 새 앱 배포 전까지 꺼 둔 유산소 기구(S15P31E101-487). 옛 앱이 CARDIO를 받지 않게 한다. 켤 때 이 목록을 비운다
    private static final Set<String> PENDING_RELEASE =
            Set.of("9001", "9002", "9003", "9004", "9005");

    @Test
    void 모든_제공_종목에_유효한_매핑이_있다() throws IOException {
        Map<String, List<String>> actual = seedRows();
        Map<String, List<String>> expected = csv("exercise-recording-metadata-expected.csv");
        assertThat(actual).hasSize(267).containsOnlyKeys(expected.keySet());
        actual.forEach(
                (id, row) -> {
                    assertThat(row).as(id).hasSize(10);
                    assertThat(row.get(5))
                            .as(id)
                            .isEqualTo(PENDING_RELEASE.contains(id) ? "FALSE" : "TRUE");
                    assertThat(row.subList(6, 8)).as(id).isEqualTo(expected.get(id).subList(1, 3));
                    new ExerciseRecordingPolicy(
                            ExerciseRecordType.valueOf(row.get(6)),
                            ExerciseWeightType.valueOf(row.get(7)));
                });
    }

    @Test
    void 장비만으로_기록방식을_추정하지_않는다() throws IOException {
        Map<String, List<String>> rows = seedRows();
        assertPolicy(rows, "0042", "WEIGHT_REPS", "EXTERNAL");
        assertPolicy(rows, "0055", "WEIGHT_REPS", "EXTERNAL");
        assertPolicy(rows, "0087", "WEIGHT_REPS", "ADDITIONAL");
        assertPolicy(rows, "0113", "DURATION", "NONE");
        assertPolicy(rows, "0285", "REPS", "NONE");
        assertPolicy(rows, "0286", "REPS", "NONE");
        assertPolicy(rows, "0171", "WEIGHT_REPS", "EXTERNAL");
    }

    @Test
    void 원본CSV와_라이선스_정보를_보존한다() throws Exception {
        byte[] original =
                Files.readAllBytes(Path.of("src/main/resources/seed/exercise/exercises.csv"));
        String digest =
                java.util.HexFormat.of()
                        .formatHex(
                                java.security.MessageDigest.getInstance("SHA-256")
                                        .digest(original));
        assertThat(digest)
                .isEqualTo(
                        Files.readString(
                                        Path.of(
                                                "src/test/resources/workout/exercise-source.sha256"))
                                .strip());
        String readme = Files.readString(Path.of("src/main/resources/seed/exercise/README.md"));
        assertThat(readme).contains("everkinetic/data", "CC BY-SA 4.0");
        assertThat(Files.readString(SEED)).contains("이 파일이 원본", "seed/exercise/exercises.csv");
    }

    // 테스트(H2)는 Flyway를 끄므로 CHECK가 돌지 않는다. 부위·장비 오타가 배포 기동 실패로 터지지 않게 여기서 막는다
    @Test
    void 모든_행의_부위와_장비가_enum_값이다() throws IOException {
        seedRows()
                .forEach(
                        (id, row) -> {
                            assertThat(BodyPart.valueOf(row.get(3))).as(id).isNotNull();
                            assertThat(Equipment.valueOf(row.get(4))).as(id).isNotNull();
                        });
    }

    @Test
    void 가장_최근_부위_CHECK가_BodyPart_값과_같다() throws IOException {
        // 제약 이름이 나오는 V 파일 가운데 버전이 가장 높은 파일을 본다. 서식(대소문자, 줄바꿈, 공백)에 기대지 않는다
        Pattern name = Pattern.compile("(?i)\\bck_exercise_body_part\\b");
        Path latest;
        try (var files = Files.list(Path.of("src/main/resources/db/migration"))) {
            latest =
                    files.filter(p -> p.getFileName().toString().matches("V\\d+__.*\\.sql"))
                            .filter(p -> name.matcher(uncheckedRead(p)).find())
                            .max(java.util.Comparator.comparing(ExerciseCatalogSeedTest::version))
                            .orElseThrow();
        }
        Matcher check =
                Pattern.compile(
                                "(?is)\\bck_exercise_body_part\\s+CHECK\\s*\\(\\s*body_part\\s+IN\\s*\\(([^)]*)\\)")
                        .matcher(Files.readString(latest));
        assertThat(check.find()).as("%s에서 ck_exercise_body_part의 허용값 목록을 읽지 못했다", latest).isTrue();
        List<String> allowed =
                Arrays.stream(check.group(1).split(","))
                        .map(s -> s.strip().replace("'", ""))
                        .toList();
        assertThat(allowed)
                .as(latest.toString())
                .containsExactlyInAnyOrder(
                        Arrays.stream(BodyPart.values()).map(Enum::name).toArray(String[]::new));
    }

    private static java.math.BigInteger version(Path migration) {
        String file = migration.getFileName().toString();
        return new java.math.BigInteger(file.substring(1, file.indexOf("__")));
    }

    private static String uncheckedRead(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    // 원본 PNG가 없는 제공 운동. 0244는 SVG만 없고 PNG는 있다
    private static final Set<String> WITHOUT_IMAGE =
            Set.of(
                    "0003", "0006", "0007", "0010", "0011", "0012", "0040", "0047", "0073", "0084",
                    "0088", "0089", "0097", "0200", "0230", "0283", "0298", "0300");

    @Test
    void 그림이_있는_운동만_시작_끝_자세_파일_이름을_가진다() throws IOException {
        seedRows()
                .forEach(
                        (id, row) -> {
                            List<String> images = row.subList(8, 10);
                            if (WITHOUT_IMAGE.contains(id)) {
                                assertThat(images).as(id).containsOnlyNulls();
                            } else {
                                // 그림을 바꾸면 새 파일 이름을 쓰므로(README) 원본 ID와 자세만 고정한다
                                assertThat(images.get(0))
                                        .as(id)
                                        .startsWith(id + "-relaxation")
                                        .endsWith(".png");
                                assertThat(images.get(1))
                                        .as(id)
                                        .startsWith(id + "-tension")
                                        .endsWith(".png");
                            }
                        });
    }

    private static void assertPolicy(
            Map<String, List<String>> rows, String id, String recordType, String weightType) {
        assertThat(rows.get(id)).hasSize(10);
        assertThat(rows.get(id).subList(6, 8)).isEqualTo(List.of(recordType, weightType));
    }

    private static Map<String, List<String>> seedRows() throws IOException {
        Map<String, List<String>> rows = new LinkedHashMap<>();
        Pattern token = Pattern.compile("'((?:''|[^'])*)'|\\b(TRUE|FALSE|NULL)\\b");
        for (String line : Files.readAllLines(SEED)) {
            if (!line.stripLeading().startsWith("('")) continue;
            Matcher matcher = token.matcher(line);
            List<String> values = new ArrayList<>();
            while (matcher.find())
                values.add(
                        matcher.group(1) == null
                                ? ("NULL".equals(matcher.group(2)) ? null : matcher.group(2))
                                : matcher.group(1).replace("''", "'"));
            assertThat(rows.put(values.getFirst(), values)).as("duplicate source_id").isNull();
        }
        return rows;
    }

    private static Map<String, List<String>> csv(String name) throws IOException {
        Map<String, List<String>> rows = new LinkedHashMap<>();
        List<String> lines =
                Files.readAllLines(
                        Path.of("src/test/resources/workout", name), StandardCharsets.UTF_8);
        for (String line : lines.subList(1, lines.size())) {
            List<String> values =
                    Arrays.stream(line.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)", -1))
                            .map(
                                    s ->
                                            s.startsWith("\"")
                                                    ? s.substring(1, s.length() - 1)
                                                            .replace("\"\"", "\"")
                                                    : s)
                            .toList();
            assertThat(rows.put(values.getFirst(), values))
                    .as("duplicate expected source_id")
                    .isNull();
        }
        return rows;
    }
}
