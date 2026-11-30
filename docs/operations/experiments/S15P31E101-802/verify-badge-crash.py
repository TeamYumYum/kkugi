"""Prove first-meal badge recovery after abrupt app exits in an isolated Compose project."""

import argparse
import hashlib
import http.client
import json
import sys
import tempfile
import time
from contextlib import closing
from datetime import datetime
from pathlib import Path
from uuid import uuid4

HANDLER = "member.first-record-badge-notification"
PROJECT = "kkugi-portfolio-crash-proof"


def query(sql):
    return bench.mysql(sql, "nyamnyam")


def eventually(read, accept, seconds=45):
    deadline = time.monotonic() + seconds
    while True:
        value = read()
        if accept(value):
            return value
        if time.monotonic() >= deadline:
            raise RuntimeError(f"Condition timed out; last observation: {value}")
        time.sleep(0.2)


def snapshot(member_id):
    badge_filter = f"member_id={member_id} AND badge_id={badge_id}"
    key_filter = f"member_id={member_id} AND notification_key='BADGE:{badge_id}'"
    publications = query(
        "SELECT id, attempts, processed_at IS NOT NULL FROM event_publication "
        f"WHERE handler_id='{HANDLER}' AND JSON_EXTRACT(payload, '$.memberId')={member_id} "
        f"AND JSON_EXTRACT(payload, '$.badgeId')={badge_id} ORDER BY id"
    )
    return {
        "meals": int(query(f"SELECT COUNT(*) FROM meal WHERE member_id={member_id}")[0]),
        "badges": int(query(f"SELECT COUNT(*) FROM member_badge WHERE {badge_filter}")[0]),
        "notifications": [
            row.split("\t")
            for row in query(
                "SELECT id, sent_at, read_at, updated_at FROM member_notification "
                f"WHERE {key_filter} ORDER BY id"
            )
        ],
        "publications": [list(map(int, row.split("\t"))) for row in publications],
    }


def sleeping_connections():
    return query("SELECT ID FROM information_schema.PROCESSLIST WHERE STATE='User sleep' AND DB='nyamnyam'")


def prepare_member():
    account = api("/auth/login/dev", {"email": f"crash-{uuid4().hex}@synthetic.kkugi.test"})
    token = account["accessToken"]
    api(
        "/members/me/onboarding",
        {
            "nickname": f"Crash{uuid4().hex[:6]}",
            "healthGoal": "LOSE",
            "gender": "MALE",
            "birthDate": "1997-01-01",
            "heightCm": 173,
            "weightKg": 76,
            "activityLevel": "LIGHT",
        },
        token,
    )
    return int(account["memberId"]), token


def api(path, body=None, token=None):
    with closing(http.client.HTTPConnection(bench.APP, timeout=12)) as connection:
        return bench.api(connection, path, body, token)


def run_case(jar, after_insert):
    label = "after-notification-commit" if after_insert else "before-notification-insert"
    member_id, token = prepare_member()
    if after_insert:
        trigger = (
            "BEFORE UPDATE ON event_publication FOR EACH ROW "
            f"SET @portfolio_pause = IF(OLD.handler_id='{HANDLER}' "
            f"AND JSON_EXTRACT(OLD.payload, '$.memberId')={member_id} "
            "AND OLD.processed_at IS NULL AND NEW.processed_at IS NOT NULL, SLEEP(120), 0)"
        )
    else:
        trigger = (
            "BEFORE INSERT ON member_notification FOR EACH ROW "
            f"SET @portfolio_pause = IF(NEW.member_id={member_id} "
            f"AND NEW.notification_key='BADGE:{badge_id}', SLEEP(120), 0)"
        )
    query(f"CREATE TRIGGER portfolio_gate {trigger}")
    db_date = query("SELECT CURRENT_DATE")[0]
    body = {
        "clientUuid": str(uuid4()),
        "clientRevision": 1,
        "eatenAt": datetime.fromisoformat(db_date).replace(tzinfo=bench.KST).isoformat(),
        "mealType": "BREAKFAST",
        "items": [{"foodId": food_id, "grams": 125}],
    }
    response_bodies = api("/meals", body, token)["newBadges"]
    if not response_bodies:
        raise RuntimeError("The successful response did not show the first badge")
    sleepers = eventually(sleeping_connections, bool, 15)
    before = snapshot(member_id)
    expected_before = 1 if after_insert else 0
    if len(before["notifications"]) != expected_before or before["meals"] != 1 or before["badges"] != 1:
        raise RuntimeError(f"Fault was injected at the wrong boundary: {before}")
    if len(before["publications"]) != 1 or before["publications"][0][2] != 0:
        raise RuntimeError(f"Expected precisely one uncompleted notification publication: {before}")
    if after_insert:
        notice_id = int(before["notifications"][0][0])
        api(f"/members/me/notifications/{notice_id}/read", {}, token)
        before = snapshot(member_id)
        if before["notifications"][0][2] == "NULL":
            raise RuntimeError("The existing notification could not be marked as read")
    started = time.monotonic()
    bench.compose("kill", "-s", "SIGKILL", "app")
    for connection_id in sorted(set(sleepers) | set(sleeping_connections())):
        if connection_id in sleeping_connections():
            query(f"KILL CONNECTION {int(connection_id)}")
    query("DROP TRIGGER portfolio_gate")
    bench.start(jar)
    healthy_at = time.monotonic()
    after = eventually(
        lambda: snapshot(member_id),
        lambda state: len(state["publications"]) == 1 and state["publications"][0][2] == 1,
    )
    if after["meals"] != 1 or after["badges"] != 1 or len(after["notifications"]) != 1:
        raise RuntimeError(f"Recovery violated the business invariant: {after}")
    if after_insert and before["notifications"] != after["notifications"]:
        raise RuntimeError("Replaying the notification changed its ID or timestamps")
    publication_before, publication_after = before["publications"][0], after["publications"][0]
    if publication_before[0] != publication_after[0] or publication_before[1] >= publication_after[1]:
        raise RuntimeError("Expected the relay to revisit the same publication")
    result = {
        "case": label,
        "before_kill": before,
        "after_recovery": after,
        "immediate_badge_count": len(response_bodies),
        "seconds_from_kill_request_to_healthy": round(healthy_at - started, 3),
        "seconds_from_kill_request_to_first_completed_observation": round(time.monotonic() - started, 3),
    }
    print(json.dumps(result), flush=True)
    return result


def verify_variant(variant):
    metrics = bench.request(bench.METRICS).decode("utf-8")
    event_pools = [
        line for line in metrics.splitlines()
        if line.startswith("executor_pool_max_threads")
        and any(f'name="{name}"' in line for name in ("eventExecutor", "eventRecoveryExecutor"))
    ]
    recovery_present = any('name="eventRecoveryExecutor"' in line for line in event_pools)
    if recovery_present != (variant == "isolated"):
        raise RuntimeError(f"Unexpected event execution mode: {event_pools}")
    return event_pools


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("loadtest", type=Path)
    parser.add_argument("jar", type=Path)
    parser.add_argument("report", type=Path)
    parser.add_argument("--variant", choices=("shared", "isolated"), required=True)
    parser.add_argument("--use-jar-default", action="store_true")
    args = parser.parse_args()
    sys.path.insert(0, str(args.loadtest.resolve()))
    global bench, badge_id, food_id
    from tools.growth638 import bench

    project = f"{PROJECT}-{uuid4().hex[:8]}"
    bench.COMPOSE[2:2] = ["-p", project]
    result = {
        "project": project,
        "variant": args.variant,
        "uses_jar_default": args.use_jar_default,
        "signal": "SIGKILL",
        "cases": [],
    }
    with args.jar.open("rb") as jar:
        result["jar_sha256"] = hashlib.file_digest(jar, "sha256").hexdigest()
    bench.write_json(args.report, result)
    with tempfile.TemporaryDirectory() as temp_dir:
        override = Path(temp_dir) / "relay-bench.json"
        settings = {"kkugi.event.publication.relay-isolated": args.variant == "isolated"}
        env = {"SPRING_APPLICATION_JSON": json.dumps(settings)}
        override.write_text(json.dumps({"services": {"app": {"environment": env}}}), encoding="utf-8")
        if not args.use_jar_default:
            bench.COMPOSE.extend(["-f", str(override)])
        try:
            bench.compose("up", "-d", "--wait", "mysql", "redis", "proxy")
            bench.proxy(0)
            bench.start(args.jar)
            result["event_pool_metrics"] = verify_variant(args.variant)
            badge_id = int(query("SELECT id FROM badge WHERE condition_kind='FIRST_RECORD' AND category='DIET'")[0])
            food_id = int(query("SELECT MIN(id) FROM food WHERE is_active")[0])
            for after_insert in (False, True):
                result["cases"].append(run_case(args.jar, after_insert))
                bench.write_json(args.report, result)
        finally:
            bench.compose("down", "--volumes")


if __name__ == "__main__":
    main()
