"""단계적 합류 측정 결과를 표로 낸다. 사용법: python analyze_gradual.py out/g20-image-1 ..."""
import gzip
import json
import os
import re
import statistics
import sys
from collections import defaultdict

PHASES = ("g10", "g25", "g50a", "g50b")
OPS = ("meal_post", "meals_get", "summary")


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
    w = metrics_window(f"{d}/metrics.txt", t1, t1 + 30000)
    row = {"run": d.split("/")[-1], "variant": meta["variant"], "up_s": round(meta["up_ms"] / 1000, 1),
           "pend_max_30s": int(max(w.get("hikaricp_connections_pending", [0]))),
           "usage_max_30s_ms": round(max(w.get("hikaricp_connections_usage_seconds_max", [0])) * 1000)}
    fails = []
    for ph in PHASES:
        slow = n = 0
        for op in OPS:
            k = f"{{scenario:{ph},op:{op}}}"
            slow += int(val(s, "slow" + k, "count"))
            n += int(val(s, "http_req_duration" + k, "count"))
            fails.append(val(s, "http_req_failed" + k, "rate"))
        mk = f"http_req_duration{{scenario:{ph},op:meal_post}}"
        row[ph] = {"meal_p99": round(val(s, mk, "p(99)")), "meal_max": round(val(s, mk, "max")),
                   "meal_n": int(val(s, mk, "count")), "slow": slow, "n": n}
    row["fail_max"] = max(fails)
    rows.append(row)

print("| 실행 | 기동(s) | 10% 저장 최대 | 25% 저장 최대 | 50%(12-30s) 저장 p99/최대 | 50%(30-60s) 저장 p99 | 300ms 초과 10%/25%/50%a | 30초 풀 대기 최대 | 30초 연결 점유 최대(ms) | 실패율 |")
print("|" + "---|" * 10)
for r in rows:
    print(f"| {r['run']} | {r['up_s']} | {r['g10']['meal_max']} | {r['g25']['meal_max']} | {r['g50a']['meal_p99']}/{r['g50a']['meal_max']} | "
          f"{r['g50b']['meal_p99']} | {r['g10']['slow']}/{r['g10']['n']}, {r['g25']['slow']}/{r['g25']['n']}, {r['g50a']['slow']}/{r['g50a']['n']} | "
          f"{r['pend_max_30s']} | {r['usage_max_30s_ms']} | {round(r['fail_max'], 3)} |")

by = defaultdict(list)
for r in rows:
    by[r["variant"]].append(r)
print("\n| 변형 | 회차 | 0-30초 저장 최대 중앙(ms) | 0-30초 300ms 초과 합 | 50%(30-60s) 저장 p99 중앙 | 연결 점유 최대 중앙(ms) | 풀 대기 최대 범위 |")
print("|" + "---|" * 7)
for v, rs in by.items():
    first_max = [max(r[p]["meal_max"] for p in PHASES[:3]) for r in rs]
    slow = sum(r[p]["slow"] for r in rs for p in PHASES[:3])
    n = sum(r[p]["n"] for r in rs for p in PHASES[:3])
    pend = [r["pend_max_30s"] for r in rs]
    print(f"| {v} | {len(rs)} | {round(statistics.median(first_max))} | {slow}/{n} | {round(statistics.median(r['g50b']['meal_p99'] for r in rs))} | "
          f"{round(statistics.median(r['usage_max_30s_ms'] for r in rs))} | {min(pend)}에서 {max(pend)} |")
json.dump(rows, open(sys.argv[1].rstrip("/").rsplit("/", 1)[0] + "/results-gradual.json", "w", encoding="utf-8"), ensure_ascii=False, indent=1)
