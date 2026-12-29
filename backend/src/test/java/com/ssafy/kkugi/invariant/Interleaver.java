package com.ssafy.kkugi.invariant;

import com.ssafy.kkugi.invariant.Footprint.Access;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.LongPredicate;

/**
 * 두 작업을 SQL 한 문장씩 번갈아 진행시켜 실행 순서를 정한다. 작업 스레드는 SQL, 커밋, 외부 호출 앞과 커밋 뒤에서 멈추고, 조종 스레드가 한 번에 하나만 풀어
 * 준다. 풀린 작업이 DB 잠금을 기다리면 다른 작업으로 넘어간다.
 */
final class Interleaver {
    /** 서버가 이 지점에서 꺼졌다. 업무 코드의 {@code catch (Exception)}이 삼키지 못하게 Error로 둔다. */
    static final class Crash extends Error {
        Crash() {
            super("서버가 꺼졌다", null, false, false);
        }
    }

    enum State {
        RUNNING,
        PARKED,
        BLOCKED,
        DONE
    }

    /** 고른 순서와 그때 고를 수 있던 가짓수. */
    record Step(int choice, int options) {}

    record Trace(List<Step> steps, List<String> sql, boolean diverged, boolean hung) {}

    private static final ThreadLocal<Op> CURRENT = new ThreadLocal<>();
    private static final long HANG_NANOS = 20_000_000_000L;

    /** 외래 키로 이어진 부모 테이블. 처음 상태를 만들 때 스키마에서 읽는다. */
    static volatile Map<String, Set<String>> parents = Map.of();

    /** 한 요청이나 한 배치 실행. */
    static final class Op {
        final String name;
        private final Callable<?> body;
        private final int crashAt;
        private Interleaver control;
        private State state = State.RUNNING;
        private boolean released;
        private String at = "시작";
        private final Set<Connection> open = new LinkedHashSet<>();
        private volatile long connectionId;
        private boolean crashed;
        private Footprint others;
        private final Map<Connection, List<Access>> transactions = new HashMap<>();
        private boolean movable;
        final Footprint footprint = new Footprint();
        final List<String> labels = new ArrayList<>();
        boolean grew;
        int gates;
        Object result;
        Throwable error;

        /**
         * @param crashAt 서버가 꺼지는 지점의 번호. 음수면 꺼지지 않는다
         */
        Op(String name, Callable<?> body, int crashAt) {
            this.name = name;
            this.body = body;
            this.crashAt = crashAt;
        }

        Op(String name, Callable<?> body) {
            this(name, body, -1);
        }

        /** 상대가 건드리는 테이블을 알려 준다. 그러면 결과가 같은 순서를 하나만 돌린다. */
        Op against(Footprint others) {
            this.others = others;
            return this;
        }

        boolean crashed() {
            return crashed;
        }

        private void run() {
            CURRENT.set(this);
            try {
                stop("시작", null);
                result = body.call();
            } catch (Throwable e) {
                error = e;
            } finally {
                CURRENT.remove();
                synchronized (control) {
                    state = State.DONE;
                    control.notifyAll();
                }
            }
        }

        /**
         * 여기서 멈춘 채 상대가 진행하는 것과, 다음 단계까지 간 뒤 상대가 진행하는 것의 결과가 같은지. 트랜잭션의 첫 SQL은 읽기 시점을 정하므로 늘 다르다고
         * 본다.
         */
        private boolean movable(String label, Connection connection) {
            if (label.equals("COMMIT")) {
                List<Access> done = transactions.remove(connection);
                return others != null
                        && (done == null
                                || done.stream()
                                        .map(a -> new Access(Set.of(), locked(a), a.inserts()))
                                        .noneMatch(others::conflictsWith));
            }
            if (label.equals("커밋 직후")) {
                return others != null;
            }
            if (connection == null) {
                Access access = Access.of(label, parents);
                grew |= footprint.add(access);
                return others != null && !others.conflictsWith(access);
            }
            Access access = Access.of(label, parents);
            grew |= footprint.add(access);
            boolean first = !transactions.containsKey(connection);
            transactions.computeIfAbsent(connection, c -> new ArrayList<>()).add(access);
            return others != null && !first && !others.conflictsWith(access);
        }

        private static Set<String> locked(Access access) {
            Set<String> tables = new HashSet<>(access.writes());
            if (!access.writes().isEmpty()) {
                tables.addAll(access.reads());
            }
            return tables;
        }

        private void stop(String label, Connection connection) {
            if (crashed) {
                throw new Crash();
            }
            labels.add(label + (autoCommit(connection) ? AUTO_COMMIT : ""));
            boolean canMove = movable(label, connection);
            if (connection != null) {
                open.add(connection);
                connectionId = idOf(connection);
            }
            synchronized (control) {
                at = label;
                movable = canMove;
                state = State.PARKED;
                control.notifyAll();
                while (!released) {
                    try {
                        control.wait();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                }
                released = false;
                state = State.RUNNING;
            }
            if (gates++ == crashAt) {
                crashed = true;
                // 연결이 끊기면 DB가 열린 트랜잭션을 되돌린다
                for (Connection each : open) {
                    try {
                        if (!each.isClosed() && !each.getAutoCommit()) {
                            each.rollback();
                        }
                    } catch (SQLException e) {
                        throw new IllegalStateException(e);
                    }
                }
                throw new Crash();
            }
        }
    }

    private static long idOf(Connection connection) {
        try {
            // 드라이버는 실행 때만 클래스패스에 있다
            Class<?> type = Class.forName("com.mysql.cj.jdbc.JdbcConnection");
            return (long) type.getMethod("getId").invoke(connection.unwrap(type));
        } catch (SQLException | ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 멈출 지점. 조종받지 않는 스레드는 그냥 지나간다. */
    static void gate(String label, Connection connection) {
        Op op = CURRENT.get();
        if (op != null) {
            op.stop(label, connection);
        }
    }

    static void gate(String label) {
        gate(label, null);
    }

    static void closed(Connection connection) {
        Op op = CURRENT.get();
        if (op != null) {
            op.open.remove(connection);
            op.transactions.remove(connection);
        }
    }

    /** 트랜잭션 밖에서 바로 커밋되는 SQL의 이름 뒤에 붙는다. */
    static final String AUTO_COMMIT = " -- 바로 커밋";

    private static boolean autoCommit(Connection connection) {
        try {
            return connection != null && connection.getAutoCommit();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    static void rolledBack(Connection connection) {
        Op op = CURRENT.get();
        if (op != null) {
            op.transactions.remove(connection);
        }
    }

    /** 이 스레드를 조종하고 있는지. */
    static boolean controlled() {
        return CURRENT.get() != null;
    }

    private final LongPredicate waitsForLock;
    private final int bound;

    /**
     * @param waitsForLock 이 DB 연결이 잠금을 기다리는지
     * @param bound 멈출 이유가 없는데 다른 작업으로 넘어가는 횟수의 상한
     */
    Interleaver(LongPredicate waitsForLock, int bound) {
        this.waitsForLock = waitsForLock;
        this.bound = bound;
    }

    /** {@code prefix}대로 고르고, 그 뒤로는 되도록 하던 작업을 이어 간다. */
    Trace run(List<Op> ops, List<Step> prefix) {
        for (Op op : ops) {
            op.control = this;
            Thread thread = new Thread(op::run, "event-op-" + op.name);
            thread.setDaemon(true);
            thread.start();
        }
        List<Step> steps = new ArrayList<>();
        List<String> sql = new ArrayList<>();
        Op last = null;
        int switches = 0;
        boolean diverged = false;
        while (true) {
            if (!settle(ops)) {
                return new Trace(steps, sql, diverged, true);
            }
            List<Op> ready = new ArrayList<>();
            synchronized (this) {
                for (Op op : ops) {
                    if (op.state == State.PARKED) {
                        ready.add(op);
                    }
                }
            }
            if (ready.isEmpty()) {
                return new Trace(steps, sql, diverged, false);
            }
            boolean canStay = last != null && ready.remove(last);
            if (canStay) {
                ready.addFirst(last);
            }
            boolean stay = canStay && (switches >= bound || last.movable);
            int options = stay ? 1 : ready.size();
            int choice = 0;
            if (steps.size() < prefix.size()) {
                Step wanted = prefix.get(steps.size());
                choice = Math.min(wanted.choice(), options - 1);
                diverged |= wanted.options() != options;
            }
            if (canStay && choice > 0) {
                switches++;
            }
            steps.add(new Step(choice, options));
            last = ready.get(choice);
            sql.add(last.name + ": " + last.at);
            synchronized (this) {
                last.state = State.RUNNING;
                last.released = true;
                notifyAll();
            }
        }
    }

    /** 모든 작업이 멈추거나, 끝나거나, 잠금을 기다릴 때까지 기다린다. 끝내 안 되면 false다. */
    private boolean settle(List<Op> ops) {
        long deadline = System.nanoTime() + HANG_NANOS;
        while (true) {
            boolean anyParked = false;
            boolean anyBlocked = false;
            for (Op op : ops) {
                State state = await(op, deadline);
                if (state == null) {
                    return false;
                }
                anyParked |= state == State.PARKED;
                anyBlocked |= state == State.BLOCKED;
            }
            if (anyParked || !anyBlocked) {
                return true;
            }
            // 남은 작업이 모두 잠금을 기다린다. InnoDB가 데드락을 풀거나 잠금 대기 시간이 지나야 한다
            if (System.nanoTime() > deadline) {
                return false;
            }
        }
    }

    private State await(Op op, long deadline) {
        int polls = 0;
        while (true) {
            synchronized (this) {
                if (op.state == State.PARKED || op.state == State.DONE) {
                    return op.state;
                }
                boolean wasBlocked = op.state == State.BLOCKED;
                if (!wasBlocked) {
                    try {
                        wait(polls < 5 ? 1 : 3);
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                    if (op.state == State.PARKED || op.state == State.DONE) {
                        return op.state;
                    }
                }
            }
            if ((polls++ >= 4 || op.state == State.BLOCKED) && waitsForLock.test(op.connectionId)) {
                synchronized (this) {
                    if (op.state == State.RUNNING || op.state == State.BLOCKED) {
                        op.state = State.BLOCKED;
                    }
                    return op.state;
                }
            }
            synchronized (this) {
                if (op.state == State.BLOCKED) {
                    op.state = State.RUNNING;
                }
            }
            if (System.nanoTime() > deadline) {
                return null;
            }
        }
    }

    /** 다음에 돌릴 순서. 다 돌렸으면 null이다. */
    static List<Step> next(List<Step> steps) {
        List<Step> next = new ArrayList<>(steps);
        while (!next.isEmpty()) {
            Step last = next.removeLast();
            if (last.choice() + 1 < last.options()) {
                next.add(new Step(last.choice() + 1, last.options()));
                return next;
            }
        }
        return null;
    }
}
