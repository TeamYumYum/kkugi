package com.ssafy.kkugi.invariant;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 작업 하나가 읽고 쓰는 테이블. 상대가 건드리지 않는 테이블만 쓰는 SQL은 상대의 어떤 단계와 자리를 바꿔도 결과가 같다. 그래서 그 앞에서는 작업을 바꾸지 않고, 같은
 * 결과가 되는 다음 지점에서만 바꾼다.
 */
final class Footprint {
    private static final Pattern TABLE =
            Pattern.compile(
                    "\\b(from|join|update|into)\\s+`?([a-z_]+)`?", Pattern.CASE_INSENSITIVE);

    /** 읽은 테이블, 쓰거나 잠근 테이블, 행을 넣기만 한 테이블. */
    record Access(Set<String> reads, Set<String> writes, Set<String> inserts) {
        static final Access NONE = new Access(Set.of(), Set.of(), Set.of());

        /**
         * @param parents 테이블마다 외래 키가 가리키는 테이블. 행을 넣을 때 부모 행을 함께 잠근다
         */
        static Access of(String label, Map<String, Set<String>> parents) {
            if (label.startsWith("결제사")) {
                return new Access(Set.of(), Set.of("@결제사"), Set.of());
            }
            String sql = label.strip().toLowerCase(Locale.ROOT);
            Set<String> reads = new HashSet<>();
            Set<String> writes = new HashSet<>();
            Set<String> inserts = new HashSet<>();
            boolean select = sql.startsWith("select") || sql.startsWith("with");
            boolean locks = sql.contains("for update") || sql.contains("for share");
            Matcher found = TABLE.matcher(sql);
            boolean target = !select;
            while (found.find()) {
                String table = found.group(2);
                if (target) {
                    target = false;
                    // 발행 기록은 번호 말고 유일 키가 없어 두 작업이 넣는 순서가 결과를 바꾸지 않는다
                    if (sql.startsWith("insert") && table.equals("event_publication")) {
                        inserts.add(table);
                    } else {
                        writes.add(table);
                    }
                    reads.addAll(parents.getOrDefault(table, Set.of()));
                    if (sql.startsWith("delete")) {
                        parents.forEach(
                                (child, of) -> {
                                    if (of.contains(table)) {
                                        reads.add(child);
                                    }
                                });
                    }
                } else {
                    (locks || !select ? writes : reads).add(table);
                }
            }
            return new Access(reads, writes, inserts);
        }

        private boolean touches(Set<String> tables) {
            return reads.stream().anyMatch(tables::contains)
                    || writes.stream().anyMatch(tables::contains)
                    || inserts.stream().anyMatch(tables::contains);
        }
    }

    private final Set<String> touched = new HashSet<>();
    private final Set<String> written = new HashSet<>();
    private final Set<String> inserted = new HashSet<>();

    /**
     * @return 새로 알게 된 테이블이 있는지
     */
    boolean add(Access access) {
        boolean grew = touched.addAll(access.reads()) | written.addAll(access.writes());
        grew |= touched.addAll(access.writes());
        grew |= inserted.addAll(access.inserts());
        return grew;
    }

    /** 이 단계의 순서를 상대의 단계와 바꾸면 결과가 달라질 수 있는지. */
    boolean conflictsWith(Access step) {
        if (step.touches(written)) {
            return true;
        }
        if (step.writes().stream().anyMatch(t -> touched.contains(t) || inserted.contains(t))) {
            return true;
        }
        return step.reads().stream().anyMatch(inserted::contains)
                || step.inserts().stream().anyMatch(touched::contains);
    }

    boolean include(Footprint other) {
        return touched.addAll(other.touched)
                | written.addAll(other.written)
                | inserted.addAll(other.inserted);
    }
}
