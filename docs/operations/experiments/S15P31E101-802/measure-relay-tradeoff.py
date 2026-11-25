"""Compare notification recovery modes with reproducible synthetic HTTP traffic."""

import argparse
import concurrent.futures
import hashlib
import http.client
import json
import math
import re
import subprocess
import sys
import tempfile
import threading
import time
from contextlib import closing
from datetime import datetime, timezone
from pathlib import Path
from uuid import uuid4

HANDLER = "member.first-record-badge-notification"
EVENT = "com.ssafy.kkugi.domain.growth.event.FirstRecordBadgeAwarded"
BACKLOG = 1000
RPS = 10
TARGET_SECONDS = 20
DURATION = 40
DELAY_SECONDS = 0.015


def sql(statement):
    return bench.mysql(statement, "nyamnyam")


def api(path, body, token=None):
    with closing(http.client.HTTPConnection(bench.APP, timeout=8)) as connection:
        return bench.api(connection, path, body, token)


def prepare_accounts(count):
    accounts = []
    for _ in range(count):
        suffix = uuid4().hex[:8]
        account = api("/auth/login/dev", {"email": f"relay-{suffix}@synthetic.kkugi.test"})
        token = account["accessToken"]
        api("/members/me/onboarding", {
            "nickname": f"Lab{suffix}",
            "healthGoal": "LOSE",
            "gender": "MALE",
            "birthDate": "1997-01-01",
            "heightCm": 173,
            "weightKg": 76,
            "activityLevel": "LIGHT",
        }, token)
        accounts.append((int(account["memberId"]), token))
    return accounts


def prepare_backlog(seed_member, badge_id, prefix):
    sql(
        "INSERT INTO member(nickname, status, role, onboarded_at) "
        f"WITH RECURSIVE numbers(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM numbers WHERE n<{BACKLOG}) "
        f"SELECT CONCAT('{prefix}',n), m.status,m.role,m.onboarded_at "
        f"FROM numbers JOIN member m ON m.id={seed_member}"
    )
    sql(
        "INSERT INTO member_badge(member_id,badge_id,earned_at,evidence_streak_count) "
        f"SELECT id,{badge_id},NOW(6),0 FROM member WHERE nickname LIKE '{prefix}%'"
    )


def launch_backlog(prefix, badge_id):
    row = sql(
        "SET @start=NOW(6); "
        "INSERT INTO event_publication(event_type,handler_id,payload,attempts,next_attempt_at,created_at) "
        f"SELECT '{EVENT}','{HANDLER}',JSON_OBJECT('memberId',id,'badgeId',{badge_id},"
        "'badgeName','Benchmark','syntheticMember',TRUE),1,@start,@start "
        f"FROM member WHERE nickname LIKE '{prefix}%'; SELECT LAST_INSERT_ID(), ROW_COUNT();"
    )[0]
    first, count = map(int, row.split())
    if count != BACKLOG:
        raise RuntimeError(f"Expected {BACKLOG} publications, got {count}")
    return first


def record_meal(account, food_id, eaten_at, due, sequence, probe, strict=False):
    member_id, token = account
    started = time.perf_counter()
    error_type = None
    http_status = None
    error_code = None
    try:
        payload = json.dumps({
            "clientUuid": str(uuid4()),
            "clientRevision": 1,
            "eatenAt": eaten_at,
            "mealType": "BREAKFAST",
            "items": [{"foodId": food_id, "grams": 125}],
        }).encode("utf-8")
        headers = {
            "Authorization": f"Bearer {token}",
            "Content-Type": "application/json",
            "X-Synthetic-Traffic": "1",
        }
        with closing(http.client.HTTPConnection(bench.APP, timeout=8)) as connection:
            connection.request("POST", "/api/v1/meals", payload, headers)
            response = connection.getresponse()
            http_status = response.status
            data = json.loads(response.read())
        if http_status not in (200, 201):
            error_type = "HttpStatus"
            code = data.get("code") or (data.get("error") or {}).get("code")
            if isinstance(code, str) and re.fullmatch(r"[A-Z][A-Z0-9_]{2,79}", code):
                error_code = code
            if strict:
                raise RuntimeError(f"Meal warm-up rejected: status={http_status} code={error_code}")
    except (OSError, ValueError, RuntimeError, http.client.HTTPException) as exc:
        if strict:
            raise
        error_type = type(exc).__name__
    return {
        "sequence": sequence,
        "probe_member_id": member_id if probe else None,
        "latency_ms": round((time.perf_counter() - started) * 1000, 3),
        "start_delay_ms": round((started - due) * 1000, 3),
        "error_type": error_type,
        "http_status": http_status,
        "error_code": error_code,
    }


def percentile(values, quantile):
    if not values:
        return None
    ordered = sorted(values)
    return ordered[math.ceil(len(ordered) * quantile) - 1]


def summarize_http(samples):
    failures = sum(row["error_type"] is not None for row in samples)
    latencies = [row["latency_ms"] for row in samples]
    return {
        "count": len(samples),
        "failures": failures,
        "failure_percent": round(100 * failures / len(samples), 3),
        "p50_ms": percentile(latencies, 0.50),
        "p99_ms": percentile(latencies, 0.99),
        "late_starts_over_100ms": sum(row["start_delay_ms"] > 100 for row in samples),
    }


def backlog_stats(first, prefix, badge_id):
    rows = sql(
        "SELECT COUNT(*), COUNT(processed_at), "
        "SUM(COALESCE(TIMESTAMPDIFF(MICROSECOND,created_at,processed_at)<=20000000,0)), "
        "COALESCE(MAX(TIMESTAMPDIFF(MICROSECOND,created_at,processed_at)),0), "
        "MAX(attempts), SUM(processed_at IS NULL AND next_attempt_at IS NULL) FROM event_publication "
        f"WHERE handler_id='{HANDLER}' AND id BETWEEN {first} AND {first+BACKLOG-1}"
    )
    ready, completed, by_target, last_us, max_attempts, exhausted = map(int, rows[0].split())
    rows = sql(
        "SELECT COUNT(*), COUNT(DISTINCT m.id) FROM member_notification n JOIN member m ON m.id=n.member_id "
        f"WHERE m.nickname LIKE '{prefix}%' AND n.notification_key='BADGE:{badge_id}'"
    )
    notices, recipients = map(int, rows[0].split())
    buckets = sql(
        "SELECT FLOOR(TIMESTAMPDIFF(MICROSECOND,created_at,processed_at)/1000000), COUNT(*) "
        f"FROM event_publication WHERE id BETWEEN {first} AND {first+BACKLOG-1} "
        f"AND handler_id='{HANDLER}' AND processed_at IS NOT NULL GROUP BY 1 ORDER BY 1"
    )
    return {
        "ready": ready,
        "completed": completed,
        "completed_by_20s": by_target,
        "last_completion_ms": last_us / 1000 if completed else None,
        "max_attempts": max_attempts,
        "exhausted": exhausted,
        "missing_notifications": BACKLOG - recipients,
        "duplicate_notifications": notices - recipients,
        "completion_second_buckets": [list(map(int, bucket.split())) for bucket in buckets],
    }


def probe_stats(probe_ids, badge_id):
    ids = ",".join(map(str, probe_ids))
    observations = sql(
        "SELECT n.member_id,p.id,p.attempts,"
        "TIMESTAMPDIFF(MICROSECOND,p.created_at,n.created_at),"
        "TIMESTAMPDIFF(MICROSECOND,p.created_at,p.processed_at) "
        "FROM event_publication p JOIN member_notification n "
        "ON n.member_id=CAST(p.payload->>'$.memberId' AS UNSIGNED) "
        f"AND n.notification_key='BADGE:{badge_id}' "
        f"WHERE p.handler_id='{HANDLER}' AND n.member_id IN ({ids}) ORDER BY n.member_id"
    )
    recorded = {}
    for row in observations:
        member, publication, attempts, to_insert, to_done = row.split()
        observation = {
            "member_id": int(member),
            "publication": int(publication),
            "attempts": int(attempts),
            "publication_to_insert_ms": int(to_insert) / 1000,
            "publication_to_processed_ms": None if to_done == "NULL" else int(to_done) / 1000,
        }
        if observation["member_id"] in recorded:
            raise RuntimeError("Probe was matched to more than one publication")
        recorded[observation["member_id"]] = observation
    matching = list(recorded.values())
    early = [recorded[member_id] for member_id in probe_ids[:TARGET_SECONDS] if member_id in recorded]
    latencies = [row["publication_to_insert_ms"] for row in early]
    return {
        "scheduled": len(probe_ids),
        "observed": len(matching),
        "first_20s_scheduled": min(TARGET_SECONDS, len(probe_ids)),
        "first_20s_observed": len(early),
        "first_20s_p50_ms": percentile(latencies, 0.50),
        "first_20s_p99_ms": percentile(latencies, 0.99),
        "retried": sum(row["attempts"] > 1 for row in matching),
        "observations": matching,
    }


def runtime_metrics():
    lines = bench.request(bench.METRICS).decode("utf-8").splitlines()
    pools = {}
    executors = {}
    for line in lines:
        if line.startswith("#"):
            continue
        name = line.partition("{")[0].partition(" ")[0]
        if name.startswith("hikaricp_connections_") and name in {
            "hikaricp_connections_active", "hikaricp_connections_pending", "hikaricp_connections_max"
        }:
            pools[name] = pools.get(name, 0) + float(line.rsplit(" ", 1)[1])
        if name in {
            "executor_active_threads", "executor_pool_max_threads",
            "executor_queued_tasks", "executor_queue_remaining_tasks"
        }:
            label = re.search(r'\bname="(eventExecutor|eventRecoveryExecutor)"', line)
            if label:
                executors.setdefault(label.group(1), {})[name] = float(line.rsplit(" ", 1)[1])
    return {"mysql_pool": pools, "executors": executors}


def verify_runtime(variant):
    observed = runtime_metrics()
    expected = {"eventExecutor": (4, 500)}
    if variant == "isolated":
        expected = {"eventExecutor": (2, 300), "eventRecoveryExecutor": (2, 200)}
    actual = {}
    for name, metrics in observed["executors"].items():
        actual[name] = (
            metrics["executor_pool_max_threads"],
            metrics["executor_queued_tasks"] + metrics["executor_queue_remaining_tasks"],
        )
    if actual != expected or observed["mysql_pool"].get("hikaricp_connections_max") != 10:
        raise RuntimeError(f"Unexpected event resource budget: {observed}")
    return observed


def sample_pool(stop, started, samples):
    while not stop.is_set():
        try:
            samples.append({
                "elapsed_ms": round((time.perf_counter()-started)*1000, 3),
                **runtime_metrics(),
            })
        except (OSError, ValueError):
            pass
        stop.wait(1.0)


def measure(scenario, accounts, probes, food_id, badge_id, prefix, eaten_at):
    first = None
    launch_ms = 0
    if prefix:
        launch_started = time.perf_counter()
        first = launch_backlog(prefix, badge_id)
        launch_ms = round((time.perf_counter() - launch_started) * 1000, 3)
    start = time.perf_counter()
    pool_samples = []
    stop = threading.Event()
    sampler = threading.Thread(target=sample_pool, args=(stop, start, pool_samples), daemon=True)
    sampler.start()
    try:
        futures = []
        with concurrent.futures.ThreadPoolExecutor(max_workers=24) as pool:
            for i in range(RPS * DURATION):
                due = start + i / RPS
                time.sleep(max(0, due-time.perf_counter()))
                probe = bool(probes) and i % RPS == 0
                account = probes[i//RPS] if probe else accounts[i % len(accounts)]
                futures.append(pool.submit(record_meal, account, food_id, eaten_at, due, i, probe))
            samples = [future.result() for future in futures]
    finally:
        stop.set()
        sampler.join()
    summary = {
        "scenario": scenario,
        "meal_fixture_time": eaten_at,
        "backlog_launch_ms": launch_ms,
        "http_first_20s": summarize_http(samples[:TARGET_SECONDS*RPS]),
        "http_all": summarize_http(samples),
        "http_samples": samples,
        "mysql_pool_samples": pool_samples,
    }
    if first is not None:
        summary["backlog"] = backlog_stats(first, prefix, badge_id)
    if probes:
        summary["new_notices"] = probe_stats([member for member, _ in probes], badge_id)
    return summary


def install_delay(prefix):
    min_id, max_id, count = map(int, sql(
        f"SELECT MIN(id), MAX(id), COUNT(*) FROM member WHERE nickname LIKE '{prefix}%'"
    )[0].split())
    if count != BACKLOG or max_id - min_id + 1 != BACKLOG:
        raise RuntimeError("Delayed synthetic members do not occupy a contiguous ID range")
    sql(
        "CREATE TRIGGER benchmark_delay BEFORE INSERT ON member_notification FOR EACH ROW "
        f"SET @relay_bench_delay = IF(NEW.member_id BETWEEN {min_id} AND {max_id}, "
        f"SLEEP({DELAY_SECONDS}), 0)"
    )


def evaluate(variant, scenarios):
    accounts = prepare_accounts(12)
    food_id = int(sql("SELECT MIN(id) FROM food WHERE is_active")[0])
    badge_id = int(sql("SELECT id FROM badge WHERE condition_kind='FIRST_RECORD' AND category='DIET'")[0])
    # The application validates that eatenAt is today and not ahead of its own wall clock.
    # Read the date from the local DB and use its midnight for every synthetic request.
    db_date = sql("SELECT CURRENT_DATE")[0]
    eaten_at = datetime.fromisoformat(db_date).replace(tzinfo=bench.KST).isoformat()
    for sequence, account in enumerate(accounts):
        record_meal(account, food_id, eaten_at, time.perf_counter(), sequence, False, strict=True)
    for scenario in scenarios:
        if sql("SELECT CURRENT_DATE")[0] != db_date:
            raise RuntimeError("Local MySQL day changed before the measurement; rerun this variant")
        mixed = scenario == "mixed"
        probes = prepare_accounts(DURATION) if mixed else []
        prefix = "bur" + uuid4().hex[:5] if scenario != "control" else None
        if prefix:
            prepare_backlog(accounts[-1][0], badge_id, prefix)
        if mixed:
            install_delay(prefix)
        try:
            result = measure(scenario, accounts, probes, food_id, badge_id, prefix, eaten_at)
        finally:
            if mixed:
                sql("DROP TRIGGER benchmark_delay")
        if sql("SELECT CURRENT_DATE")[0] != db_date:
            raise RuntimeError("Local MySQL day changed during the measurement; rerun this variant")
        brief = {
            key: value for key, value in result.items()
            if key not in {"http_samples", "mysql_pool_samples"}
        }
        if "new_notices" in brief:
            brief["new_notices"] = {key: value for key, value in result["new_notices"].items()
                                    if key != "observations"}
        print(json.dumps({"variant": variant, **brief}), flush=True)
        yield result


def file_hash(path):
    with path.open("rb") as content:
        return hashlib.file_digest(content, "sha256").hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("loadtest", type=Path)
    parser.add_argument("jar", type=Path)
    parser.add_argument("report", type=Path)
    parser.add_argument("--variant", choices=["baseline", "shared", "isolated"], required=True)
    parser.add_argument("--scenarios", nargs="+", choices=["control", "gate", "mixed"],
                        default=["gate", "mixed"])
    parser.add_argument("--isolation-property", default="kkugi.event.publication.relay-isolated")
    parser.add_argument("--use-jar-default", action="store_true")
    args = parser.parse_args()

    loadtest_root = args.loadtest.resolve()
    jar = args.jar.resolve()
    sys.path.insert(0, str(loadtest_root))
    global bench
    from tools.growth638 import bench

    project = f"kkugi-relay-tradeoff-{uuid4().hex[:8]}"
    report = {
        "variant": args.variant,
        "uses_jar_default": args.use_jar_default,
        "created_at_utc": datetime.now(timezone.utc).isoformat(),
        "jar_sha256": file_hash(jar),
        "compose_sha256": file_hash(loadtest_root / "tools/growth638/compose.yml"),
        "loadtest_bench_sha256": file_hash(loadtest_root / "tools/growth638/bench.py"),
        "loadtest_commit": subprocess.check_output(
            ["git", "-C", str(loadtest_root), "rev-parse", "HEAD"], text=True
        ).strip(),
        "backlog": BACKLOG,
        "requests_per_second": RPS,
        "duration_seconds": DURATION,
        "target_seconds": TARGET_SECONDS,
        "mixed_delay_per_backlog_notice_ms": DELAY_SECONDS * 1000,
        "runs": [],
    }

    original_compose = bench.COMPOSE.copy()
    with tempfile.TemporaryDirectory() as temp:
        override = Path(temp) / "relay-bench.json"
        env = {"SPRING_APPLICATION_JSON": json.dumps({args.isolation_property: args.variant == "isolated"})}
        override.write_text(json.dumps({"services": {"app": {"environment": env}}}), encoding="utf-8")
        bench.COMPOSE = original_compose[:2] + ["-p", project] + original_compose[2:]
        if not args.use_jar_default:
            bench.COMPOSE.extend(["-f", str(override)])
        try:
            bench.compose("up", "-d", "--wait", "mysql", "redis", "proxy")
            bench.proxy(0)
            bench.start(jar)
            report["startup_runtime_metrics"] = verify_runtime(args.variant)
            for result in evaluate(args.variant, args.scenarios):
                report["runs"].append(result)
                bench.write_json(args.report, report)
        except subprocess.CalledProcessError as exc:
            stderr = exc.stderr.decode("utf-8", errors="replace") if isinstance(exc.stderr, bytes) else exc.stderr
            if stderr:
                print(stderr, file=sys.stderr)
            raise
        finally:
            bench.compose("down", "--volumes")
            bench.COMPOSE = original_compose


if __name__ == "__main__":
    main()
