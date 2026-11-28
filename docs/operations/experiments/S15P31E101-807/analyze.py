"""S15P31E101-807 실험 집계. 사용법: python analyze.py out/<시나리오-회차> [...]

실행 폴더마다 raw/<시나리오-회차>/에 result.json과 작은 원자료(사건 시각, 가짜 AI 요청 기록, 작업·추천 행 덤프)를 남긴다.
측정용 토큰이 든 회원 파일, k6 CSV, 백엔드 로그, 작업 행 표본은 옮기지 않는다.

창(window)의 정의
  pre  : 사건 시작 전 60초
  event: 사건 시작부터 사건 끝 뒤 10초까지. 단, 최소 30초다(crash처럼 사건이 순간이면 사건 뒤 30초)

배포 회차의 사건 구간(stop_segments, 시각은 k6가 응답을 기록한 시각)
  before_stop : a_stop_request 전 60초
  stopping    : a_stop_request부터 a_stopped까지(옛 자리가 종료 중)
  stopped     : a_stopped부터 reload_b_only까지(옛 자리는 멈췄고 Nginx는 아직 그 주소를 안다)
  after       : reload_b_only 뒤 60초

old_slot_upstream은 실험 Nginx의 upstream access log(nginx-upstream.jsonl)에서 a_stop_request부터 reload_b_only 사이에
시작해 옛 자리 주소로 간 요청을 센다. 시작 시각은 msec - request_time이다. 회차 폴더에 로그가 없으면 이 항목은 null이다.
"""
import csv
import gzip
import json
import os
import re
import shutil
import sys
from collections import Counter, defaultdict

HERE = os.path.dirname(os.path.abspath(__file__))
MEAL_OPS = ("meal_post", "meals_get", "summary")


def p99(values):
    if not values:
        return None
    v = sorted(values)
    k = max(0, int(round(0.99 * len(v) + 0.5)) - 1)
    return round(v[min(k, len(v) - 1)], 1)


def read_events(d):
    events = []
    for line in open(os.path.join(d, "events.txt"), encoding="utf-8"):
        parts = line.rstrip("\n").split(" ", 2)
        if len(parts) >= 2 and parts[1].isdigit():
            events.append((parts[0], int(parts[1]), parts[2] if len(parts) > 2 else ""))
    return events


def first(events, name):
    return next((e for e in events if e[0] == name), None)


def all_of(events, name):
    return [e for e in events if e[0] == name]


def read_k6(d):
    rows = []
    with gzip.open(os.path.join(d, "k6.csv.gz"), "rt", encoding="utf-8") as f:
        for r in csv.DictReader(f):
            if r["metric_name"] != "http_req_duration":
                continue
            tags = dict(x.split("=", 1) for x in (r.get("extra_tags") or "").split("&") if "=" in x)
            rows.append({"t": int(r["timestamp"]), "ms": float(r["metric_value"]), "op": tags.get("op", "?"),
                         "status": int(r["status"] or 0), "error_code": r.get("error_code") or ""})
    return rows


def ip_owner(events):
    """IP별로 (시각, 자리, 이미지) 목록. 다시 만든 컨테이너가 같은 IP를 받을 수 있어 시각으로 가린다."""
    owners = defaultdict(list)
    for name, t, note in events:
        if name in ("slot_up", "slot_ip"):
            slot, ip, image = note.split()[:3]
            owners[ip].append((t, slot, image))
    return owners


def owner_at(owners, ip, t):
    cands = [o for o in owners.get(ip, []) if o[0] <= t + 60000]
    return max(cands)[1:] if cands else ("?", "?")


def read_tsv(path, cols):
    if not os.path.exists(path):
        return []
    out = []
    for line in open(path, encoding="utf-8"):
        parts = line.rstrip("\n").split("\t")
        if len(parts) == len(cols):
            out.append(dict(zip(cols, parts)))
    return out


def read_samples(d):
    samples = []
    cur = None
    path = os.path.join(d, "db-samples.txt")
    if not os.path.exists(path):
        return samples
    for line in open(path, encoding="utf-8", errors="replace"):
        line = line.rstrip("\n")
        if line.startswith("T "):
            cur = {"t": int(line[2:]), "rows": {}}
            samples.append(cur)
        elif cur is not None:
            p = line.split("\t")
            if len(p) == 4:
                cur["rows"][int(p[0])] = (p[1], int(p[2]), p[3])
    return samples


def takeover(samples, t_stop, logs_resumed):
    """t_stop 직전 표본에서 RUNNING이던 작업이 그 뒤 어떻게 되었는지 본다."""
    before = [s for s in samples if s["t"] <= t_stop]
    if not before:
        return None
    base = before[-1]
    after = [s for s in samples if s["t"] > t_stop]
    result = []
    for job_id, (status, attempts, token) in base["rows"].items():
        if status != "RUNNING":
            continue
        kind, at, seen_pending = "finished_same_lease", None, False
        last_seen = None
        for s in after:
            row = s["rows"].get(job_id)
            if row is None:
                kind, at = "finished_same_lease", s["t"]
                break
            last_seen = s["t"]
            if row[0] == "PENDING":
                seen_pending = True
                continue
            if row[0] == "RUNNING" and row[2] != token:
                kind, at = ("released_then_claimed" if seen_pending else "lease_expired_takeover"), s["t"]
                break
        entry = {"job_id": job_id, "attempts_before": attempts, "kind": kind,
                 "ms_from_stop": (at - t_stop) if at else None,
                 "resumed_log": job_id in logs_resumed}
        if kind == "finished_same_lease":
            entry["finished_ms_from_stop"] = (at - t_stop) if at else None
            entry.pop("ms_from_stop")
        result.append(entry)
    return result


def resumed_ids(d):
    ids = set()
    for name in os.listdir(d):
        if name.startswith("backend-") and name.endswith(".log"):
            for line in open(os.path.join(d, name), encoding="utf-8", errors="replace"):
                m = re.search(r"이어받았다\. jobId=(\d+)", line)
                if m:
                    ids.add(int(m.group(1)))
    return ids


def released_logs(d):
    out = []
    for name in sorted(os.listdir(d)):
        if name.startswith("backend-") and name.endswith(".log"):
            for line in open(os.path.join(d, name), encoding="utf-8", errors="replace"):
                if "대기로 돌린다" in line or "raceful shutdown" in line:
                    try:
                        e = json.loads(line)
                        out.append(f"{name}: {e['@timestamp'][11:23]} {e['message'][:120]}")
                    except ValueError:
                        out.append(f"{name}: {line.strip()[:160]}")
    return out


def base_scenario(scenario):
    """-par, -main 회차는 같은 시나리오를 새 이미지로 돌린 것이다."""
    for suffix in ("-par", "-main"):
        if scenario.endswith(suffix):
            return scenario[: -len(suffix)]
    return scenario


def meal_stats(rows):
    return {
        "count": len(rows),
        "5xx": sum(1 for r in rows if r["status"] >= 500),
        "connection_error": sum(1 for r in rows if r["status"] == 0),
        "count_over_2s": sum(1 for r in rows if r["ms"] > 2000),
        "p99_ms": p99([r["ms"] for r in rows]),
        "max_ms": round(max(r["ms"] for r in rows), 1) if rows else None,
    }


def stop_segments(events, rows):
    stop, stopped, reload_b = first(events, "a_stop_request"), first(events, "a_stopped"), first(events, "reload_b_only")
    if not (stop and stopped and reload_b):
        return None
    bounds = {
        "before_stop": (stop[1] - 60000, stop[1]),
        "stopping": (stop[1], stopped[1]),
        "stopped": (stopped[1], reload_b[1]),
        "after": (reload_b[1], reload_b[1] + 60000),
    }
    meal = [r for r in rows if r["op"] in MEAL_OPS]
    out = {}
    for k, (a, b) in bounds.items():
        out[k] = {"ms": [a, b], "duration_ms": b - a, "meal": meal_stats([r for r in meal if a <= r["t"] < b])}
    return out


def classify_uri(method, uri):
    if uri.startswith("/api/v1/meals") or uri.startswith("/api/v1/daily-summaries"):
        return "meal"
    if uri == "/api/v1/routine-recommendations/ai" and method == "POST":
        return "legacy_post"
    if uri.startswith("/api/v1/routine-recommendations/ai/jobs"):
        return "job_post" if method == "POST" else "job_get"
    return "other"


def _float(x):
    try:
        return float(x)
    except ValueError:
        return None


def old_slot_upstream(d, events):
    path = os.path.join(d, "nginx-upstream.jsonl")
    stop, reload_b = first(events, "a_stop_request"), first(events, "reload_b_only")
    if not (os.path.exists(path) and stop and reload_b):
        return None, []
    slot = stop[2].split()[0]
    ips = [note.split()[1] for name, t, note in events
           if name in ("slot_up", "slot_ip") and note.split()[0] == slot and t <= stop[1]]
    old = ips[-1] + ":8080"
    stopped = first(events, "a_stopped")[1]
    window_lines, reqs = [], []
    for line in open(path, encoding="utf-8", errors="replace"):
        try:
            e = json.loads(line)
        except ValueError:
            continue
        start = round((float(e["msec"]) - float(e["request_time"])) * 1000)
        if stop[1] - 5000 <= start <= reload_b[1] + 5000:
            window_lines.append(line)
        if not stop[1] <= start <= reload_b[1]:
            continue
        addrs = [a.strip() for a in e["upstream_addr"].split(",")] if e["upstream_addr"] else []
        if old not in addrs:
            continue
        i = addrs.index(old)
        ups = [x.strip() for x in e["upstream_status"].split(",")]
        cts = [x.strip() for x in e["upstream_connect_time"].split(",")]
        reqs.append({
            "start_ms_from_stop": start - stop[1],
            "phase": "stopping" if start < stopped else "stopped",
            "kind": classify_uri(e["method"], e["uri"]),
            "moved": len(addrs) > 1,
            "old_position": i,
            "old_upstream_status": ups[i] if i < len(ups) else "",
            "old_connect_s": cts[i] if i < len(cts) else "",
            "final_status": int(e["status"]),
            "request_time_s": float(e["request_time"]),
        })
    summary = {"old_addr": old, "total": len(reqs), "by_phase": {}}
    for ph in ("stopping", "stopped"):
        rs = [r for r in reqs if r["phase"] == ph]
        cts = [_float(r["old_connect_s"]) for r in rs]
        summary["by_phase"][ph] = {
            "count": len(rs),
            "by_kind": dict(Counter(r["kind"] for r in rs)),
            "moved": sum(1 for r in rs if r["moved"]),
            "not_moved": sum(1 for r in rs if not r["moved"]),
            "old_upstream_status": dict(Counter(r["old_upstream_status"] for r in rs)),
            "final_status": dict(Counter(str(r["final_status"]) for r in rs)),
            "old_connect_s_max": max([c for c in cts if c is not None], default=None),
            "old_connect_unset": sum(1 for c in cts if c is None),
            "old_connect_over_1s": sum(1 for c in cts if c is not None and c > 1),
            "request_time_s_max": max((r["request_time_s"] for r in rs), default=None),
        }
    summary["requests"] = reqs
    return summary, window_lines


def analyze(d):
    name = os.path.basename(os.path.normpath(d))
    meta = json.load(open(os.path.join(d, "meta.json"), encoding="utf-8"))
    events = read_events(d)
    ev_start = first(events, "event_start")[1]
    ev_end = first(events, "event_end")[1]
    win_pre = (ev_start - 60000, ev_start)
    win_event = (ev_start, max(ev_end + 10000, ev_start + 30000))

    rows = read_k6(d)
    by_op = {}
    for op in sorted({r["op"] for r in rows}):
        rs = [r for r in rows if r["op"] == op]
        st = Counter(r["status"] for r in rs)
        by_op[op] = {
            "count": len(rs),
            "status": {str(k): v for k, v in sorted(st.items())},
            "5xx": sum(v for k, v in st.items() if k >= 500),
            "502": st.get(502, 0), "503": st.get(503, 0), "504": st.get(504, 0),
            "connection_error": st.get(0, 0),
            "p99_pre_ms": p99([r["ms"] for r in rs if win_pre[0] <= r["t"] < win_pre[1]]),
            "p99_event_ms": p99([r["ms"] for r in rs if win_event[0] <= r["t"] < win_event[1]]),
            "p99_all_ms": p99([r["ms"] for r in rs]),
            "max_ms": round(max(r["ms"] for r in rs), 1) if rs else None,
        }
    meal = [r for r in rows if r["op"] in MEAL_OPS]
    meal_summary = {
        "count": len(meal),
        "5xx": sum(1 for r in meal if r["status"] >= 500),
        "502": sum(1 for r in meal if r["status"] == 502),
        "503": sum(1 for r in meal if r["status"] == 503),
        "connection_error": sum(1 for r in meal if r["status"] == 0),
        "non_2xx": sum(1 for r in meal if not 200 <= r["status"] < 300),
        "p99_pre_ms": p99([r["ms"] for r in meal if win_pre[0] <= r["t"] < win_pre[1]]),
        "p99_event_ms": p99([r["ms"] for r in meal if win_event[0] <= r["t"] < win_event[1]]),
        "count_over_1s": sum(1 for r in meal if r["ms"] > 1000),
        "count_over_2s": sum(1 for r in meal if r["ms"] > 2000),
    }

    # ---- 작업 정합성 ----
    jobs = read_tsv(os.path.join(d, "jobs.tsv"), ["id", "group", "status", "attempts", "rec", "failure", "created", "finished"])
    recs = read_tsv(os.path.join(d, "recs.tsv"), ["id", "group", "created", "ordinal"])
    # 앱이 한국 시간(LocalDateTime)으로 쓴 시각을 MySQL 세션(UTC)이 해석하면 9시간 늦어진다. 실험 구간보다 1시간 넘게 늦으면 되돌린다
    load_end = first(events, "load_end")[1]
    for row, keys in [(j, ("created", "finished")) for j in jobs] + [(r, ("created",)) for r in recs]:
        for k in keys:
            if row[k] and int(row[k]) > load_end + 3600 * 1000:
                row[k] = str(int(row[k]) - 9 * 3600 * 1000)
    linked = Counter(j["rec"] for j in jobs if j["rec"])
    for r in recs:
        r["jobs"] = str(linked.get(r["id"], 0))
    status = Counter(j["status"] for j in jobs)
    succeeded = [j for j in jobs if j["status"] == "SUCCEEDED"]
    rec_ids = {r["id"] for r in recs}
    # 기존 JVM이 요청을 받던 구간에는 작업 없이 추천을 만드는 것이 정상이다. 그 밖의 구간(새 버전만 받는 구간)에서 만든 것만 센다
    old_windows = []
    if meta["scenario"] == "deploy-A0":
        old_windows.append((0, 10 ** 15))
    elif meta["scenario"] == "deploy-A":
        old_windows.append((0, first(events, "a_stopped")[1]))
    elif meta["scenario"] == "deploy-C":
        old_windows.append((all_of(events, "reload_both")[0][1], all_of(events, "a_stopped")[1][1]))
    orphan = [r for r in recs if r["jobs"] == "0"]
    orphan_new_only = [r for r in orphan if not any(a <= int(r["created"]) <= b + 1000 for a, b in old_windows)]
    consistency = {
        "jobs_total": len(jobs),
        "by_status": dict(status),
        "remaining_pending_running": status.get("PENDING", 0) + status.get("RUNNING", 0),
        "succeeded_without_recommendation": sum(1 for j in succeeded if not j["rec"] or j["rec"] not in rec_ids),
        "recommendation_linked_to_multiple_jobs": sum(1 for r in recs if int(r["jobs"]) > 1),
        "recommendations_total": len(recs),
        "recommendations_without_job": len(orphan),
        "recommendations_without_job_in_new_only_window": len(orphan_new_only),
        "failure_codes": dict(Counter(j["failure"] for j in jobs if j["status"] == "FAILED")),
        "attempts_sum": sum(int(j["attempts"]) for j in jobs),
        "attempts_histogram": dict(Counter(j["attempts"] for j in jobs)),
        "by_group": {g: dict(Counter(j["status"] for j in jobs if j["group"] == g)) for g in ("new", "old")},
        "recommendations_by_group": dict(Counter(r["group"] for r in recs)),
    }

    # k6가 등록 응답(202)을 받은 작업이 DB에 모두 있고 끝났는가(유실 확인)
    k6_jobs = set()
    for line in open(os.path.join(d, "k6.log"), encoding="utf-8", errors="replace"):
        m = re.search(r"JOB new member=\d+ job=(\d+)", line)
        if m:
            k6_jobs.add(m.group(1))
    job_by_id = {j["id"]: j for j in jobs}
    consistency["registered_by_k6"] = len(k6_jobs)
    consistency["registered_missing_in_db"] = sum(1 for x in k6_jobs if x not in job_by_id)
    consistency["registered_not_finished"] = sum(1 for x in k6_jobs if x in job_by_id and job_by_id[x]["status"] not in ("SUCCEEDED", "FAILED"))

    # ---- 가짜 AI 호출 ----
    owners = ip_owner(events)
    calls = Counter()
    outcomes = Counter()
    ai_path = os.path.join(d, "ai-requests.jsonl")
    for line in open(ai_path, encoding="utf-8"):
        e = json.loads(line)
        if e.get("kind") != "request":
            continue
        slot, image = owner_at(owners, e["ip"], e["t"])
        ver = "new" if image == meta["new_image"] else ("old" if image == meta["old_image"] else "?")
        calls[ver] += 1
        outcomes[f"{ver}:{e['outcome']}"] += 1
    ai = {"calls_total": sum(calls.values()), "calls_by_version": dict(calls), "outcomes": dict(outcomes),
          "attempts_sum_vs_new_calls": [consistency["attempts_sum"], calls.get("new", 0)]}

    # ---- 기존 경로 ----
    legacy = [r for r in rows if r["op"] == "legacy_post"]
    legacy_summary = {
        "count": len(legacy),
        "status": dict(Counter(str(r["status"]) for r in legacy)),
        "no_response": sum(1 for r in legacy if r["status"] in (0, 502, 504)),
        "old_group_jobs": consistency["by_group"].get("old", {}),
    }

    # ---- 이어받기와 종료 시간 ----
    samples = read_samples(d)
    resumed = resumed_ids(d)
    handoff = None
    if meta["scenario"] == "crash":
        handoff = {"stop_event": "kill", "jobs": takeover(samples, ev_start, resumed)}
    elif base_scenario(meta["scenario"]) in ("deploy-B", "deploy-BL", "deploy-A", "deploy-C"):
        stops = all_of(events, "a_stop_request")
        handoff = []
        for s in stops:
            handoff.append({"stop_event": f"a_stop_request {s[2]}", "jobs": takeover(samples, s[1], resumed)})
    stops = [{"note": e[2]} for e in events if e[0] == "a_stopped"]
    segments = stop_segments(events, rows) if base_scenario(meta["scenario"]) in ("deploy-B", "deploy-BL") else None
    upstream, upstream_lines = old_slot_upstream(d, events)

    result = {
        "name": name, "meta": meta,
        "windows_ms": {"pre": list(win_pre), "event": list(win_event)},
        "events": [{"name": n, "t": t, "note": note} for n, t, note in events],
        "meal": meal_summary, "by_op": by_op, "consistency": consistency, "ai": ai,
        "legacy": legacy_summary, "handoff": handoff, "stops": stops,
        "stop_segments": segments, "old_slot_upstream": upstream,
        "resumed_job_ids_in_logs": sorted(resumed),
        "shutdown_log_lines": released_logs(d),
    }
    out = os.path.join(HERE, "raw", name)
    os.makedirs(out, exist_ok=True)
    json.dump(result, open(os.path.join(out, "result.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    for f in ("events.txt", "ai-requests.jsonl", "jobs.tsv", "recs.tsv", "meta.json", "slots.txt"):
        if os.path.exists(os.path.join(d, f)):
            shutil.copy(os.path.join(d, f), os.path.join(out, f))
    if upstream_lines:
        # 전체 로그는 크므로 정지 요청 5초 전부터 reload_b_only 5초 뒤까지만 남긴다
        with open(os.path.join(out, "nginx-upstream-window.jsonl"), "w", encoding="utf-8") as f:
            f.writelines(upstream_lines)
    print(json.dumps({"name": name, "meal": meal_summary, "consistency": {k: consistency[k] for k in (
        "by_status", "remaining_pending_running", "succeeded_without_recommendation", "recommendation_linked_to_multiple_jobs",
        "recommendations_without_job_in_new_only_window", "registered_missing_in_db", "registered_not_finished")},
        "ai": ai, "legacy": legacy_summary, "stops": stops, "stop_segments": segments,
        "old_slot_upstream": {k: v for k, v in (upstream or {}).items() if k != "requests"}}, ensure_ascii=False))
    return result


if __name__ == "__main__":
    for arg in sys.argv[1:]:
        analyze(arg)
