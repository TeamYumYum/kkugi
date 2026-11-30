"""변형·회차별 결과를 표로 낸다. 사용법: python analyze.py out/off-1 out/image-1 ..."""
import gzip
import json
import os
import re
import statistics
import sys
from collections import defaultdict


def metrics_window(path, a, b):
    out = defaultdict(list)
    f = gzip.open(path + ".gz", "rt", encoding="utf-8") if not os.path.exists(path) else open(path, encoding="utf-8")
    for line in f:
        m = re.match(r"(\d+) (\w+)(?:\{[^}]*\})? (\S+)", line)
        if m and a <= int(m[1]) < b:
            out[m[2]].append(float(m[3]))
    return out


def val(s, key, stat, default=0):
    return s.get(key, {}).get("values", {}).get(stat, default)


rows = []
for d in sys.argv[1:]:
    meta = json.load(open(f"{d}/meta.json"))
    s = json.load(open(f"{d}/summary.json"))["metrics"]
    t1 = meta["load_start_ms"]
    w = metrics_window(f"{d}/metrics.txt", t1, t1 + 12000)
    row = {"run": d.split("/")[-1], "variant": meta["variant"], "up_s": round(meta["up_ms"] / 1000, 1),
           "burst_min": round(val(s, "http_req_duration{scenario:burst}", "min")),
           "burst_med": round(val(s, "http_req_duration{scenario:burst}", "med")),
           "burst_max": round(val(s, "http_req_duration{scenario:burst}", "max")),
           "burst_fail": val(s, "http_req_failed{scenario:burst}", "rate"),
           "pend_max_12s": int(max(w.get("hikaricp_connections_pending", [0]))),
           "usage_max_12s_ms": round(max(w.get("hikaricp_connections_usage_seconds_max", [0])) * 1000)}
    fails = [row["burst_fail"]]
    for ph in ("s0", "s1", "s2"):
        slow = n = 0
        for op in ("meal_post", "meals_get", "summary"):
            k = f"{{scenario:{ph},op:{op}}}"
            slow += int(val(s, "slow" + k, "count"))
            n += int(val(s, "http_req_duration" + k, "count"))
            fails.append(val(s, "http_req_failed" + k, "rate"))
        row[ph] = {"meal_p99": round(val(s, f"http_req_duration{{scenario:{ph},op:meal_post}}", "p(99)")),
                   "meal_max": round(val(s, f"http_req_duration{{scenario:{ph},op:meal_post}}", "max")),
                   "slow": slow, "n": n}
    row["fail_max"] = max(fails)
    rows.append(row)

print("| 실행 | 기동(s) | 동시 저장 10건 최소/중앙/최대(ms) | 0-10s 저장 p99/최대 | 0-10s 300ms 초과 | 10-30s 저장 p99 | 30-60s 저장 p99 | 첫 12초 풀 대기 최대 | 첫 12초 연결 점유 최대(ms) | 실패율 최대 |")
print("|" + "---|" * 10)
for r in rows:
    print(f"| {r['run']} | {r['up_s']} | {r['burst_min']}/{r['burst_med']}/{r['burst_max']} | {r['s0']['meal_p99']}/{r['s0']['meal_max']} | "
          f"{r['s0']['slow']}/{r['s0']['n']} | {r['s1']['meal_p99']} | {r['s2']['meal_p99']} | {r['pend_max_12s']} | {r['usage_max_12s_ms']} | {round(r['fail_max'], 3)} |")

by = defaultdict(list)
for r in rows:
    by[r["variant"]].append(r)
print("\n| 변형 | 회차 | 기동 중앙(s) | 동시 저장 최대 중앙(ms) | 0-10s 저장 p99 중앙 | 0-10s 300ms 초과 합 | 연결 점유 최대 중앙(ms) |")
print("|" + "---|" * 7)
for v, rs in by.items():
    med = lambda f: round(statistics.median(f(r) for r in rs))
    print(f"| {v} | {len(rs)} | {statistics.median(r['up_s'] for r in rs)} | {med(lambda r: r['burst_max'])} | {med(lambda r: r['s0']['meal_p99'])} | "
          f"{sum(r['s0']['slow'] for r in rs)}/{sum(r['s0']['n'] for r in rs)} | {med(lambda r: r['usage_max_12s_ms'])} |")
json.dump(rows, open(sys.argv[1].rstrip("/").rsplit("/", 1)[0] + "/results.json", "w", encoding="utf-8"), ensure_ascii=False, indent=1)
