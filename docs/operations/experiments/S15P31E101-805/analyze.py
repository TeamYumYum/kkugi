"""S15P31E101-805 결과 집계. 사용법: python analyze.py raw c1 c2 c3 c4

구성마다 k6 요약(summary.json)과 2초 간격 표본(metrics.txt, stats.txt)을 단계 구간으로 잘라 표로 낸다.
단계 구간은 k6 로그의 SETUP_END 시각에 워밍업과 단계 길이를 더해 계산한다.
"""

import gzip
import json
import os
import re
import sys
from collections import defaultdict

WARM = int(os.environ.get("WARM_SEC", 60))
STEP = int(os.environ.get("STEP_SEC", 40))


def load_samples(path):
    """metrics.txt: '<t> <port> <name>{labels} <value>' 줄을 (port, name) 별 [(t, v)]로 읽는다."""
    out = defaultdict(list)
    opener = gzip.open if not os.path.exists(path) else open
    for line in opener(path if os.path.exists(path) else path + ".gz", "rt", encoding="utf-8"):
        m = re.match(r"(\d+) (\d+) (\w+)(?:\{[^}]*\})? (\S+)", line)
        if m:
            out[(m[2], m[3])].append((int(m[1]), float(m[4])))
    return out


def load_stats(path):
    out = defaultdict(list)
    for line in open(path, encoding="utf-8"):
        p = line.split()
        if len(p) >= 3 and p[2].endswith("%"):
            out[p[1]].append((int(p[0]), float(p[2][:-1]) / 100))
    return out


def window(series, a, b):
    return [v for t, v in series if a <= t < b]


def delta(series, a, b):
    inside = [(t, v) for t, v in series if a - 3 <= t <= b + 3]
    return inside[-1][1] - inside[0][1] if len(inside) >= 2 else 0.0


def main():
    base, configs = sys.argv[1], sys.argv[2:]
    rows = []
    for c in configs:
        d = os.path.join(base, c)
        summary = json.load(open(os.path.join(d, "summary.json"), encoding="utf-8"))["metrics"]
        setup_end = int(re.search(r"SETUP_END (\d+)", open(os.path.join(d, "k6.txt"), encoding="utf-8").read())[1]) / 1000
        samples = load_samples(os.path.join(d, "metrics.txt"))
        stats = load_stats(os.path.join(d, "stats.txt"))
        ports = sorted({p for p, _ in samples})
        backends = sorted(n for n in stats if n.startswith(("ps-b", "ps-h")))
        rates = sorted(int(k.split("scenario:r")[1].rstrip("}")) for k in summary if re.fullmatch(r"iterations\{scenario:r\d+\}", k))
        for i, rate in enumerate(rates):
            s = f"r{rate}"
            a = setup_end + WARM + i * STEP + 5  # 단계 전환 직후 5초는 뺀다
            b = setup_end + WARM + (i + 1) * STEP
            dur = summary[f"http_req_duration{{scenario:{s}}}"]["values"]
            meal = summary.get(f"http_req_duration{{scenario:{s},op:meal_post}}", {}).get("values", {})
            it = summary[f"iterations{{scenario:{s}}}"]["values"]["count"]
            drop = summary[f"dropped_iterations{{scenario:{s}}}"]["values"]["count"]
            fail = summary[f"http_req_failed{{scenario:{s}}}"]["values"]["rate"]
            acq_sum = sum(delta(samples[(p, "hikaricp_connections_acquire_seconds_sum")], a, b) for p in ports)
            acq_cnt = sum(delta(samples[(p, "hikaricp_connections_acquire_seconds_count")], a, b) for p in ports)
            use_sum = sum(delta(samples[(p, "hikaricp_connections_usage_seconds_sum")], a, b) for p in ports)
            use_cnt = sum(delta(samples[(p, "hikaricp_connections_usage_seconds_count")], a, b) for p in ports)
            pend = max([max(window(samples[(p, "hikaricp_connections_pending")], a, b) or [0]) for p in ports])
            cpu = [sum(window(stats[n], a, b)) / max(len(window(stats[n], a, b)), 1) for n in backends]
            mysql = window(stats.get("ps-mysql", []), a, b)
            rows.append({
                "config": c, "rate": rate, "achieved": round(it / STEP, 1), "dropped": int(drop),
                "fail_pct": round(fail * 100, 2),
                "p50": round(dur["med"]), "p95": round(dur["p(95)"]), "p99": round(dur["p(99)"]),
                "meal_p99": round(meal.get("p(99)", 0)),
                "cpu_cores": [round(x, 2) for x in cpu],
                "mysql_cores": round(sum(mysql) / max(len(mysql), 1), 2),
                "acquire_ms": round(acq_sum / acq_cnt * 1000, 1) if acq_cnt else 0,
                "conn_hold_ms": round(use_sum / use_cnt * 1000, 1) if use_cnt else 0,
                "pending_max": int(pend),
            })
    json.dump(rows, open(os.path.join(base, "results.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("| 구성 | 목표 rps | 처리 rps | 누락 | 실패% | p50 | p95 | p99 | 식사 저장 p99 | JVM CPU(코어) | MySQL CPU | 연결 획득 평균 ms | 연결 보유 평균 ms | 대기 최대 |")
    print("|" + "---|" * 14)
    for r in rows:
        print(f"| {r['config']} | {r['rate']} | {r['achieved']} | {r['dropped']} | {r['fail_pct']} | {r['p50']} | {r['p95']} | {r['p99']} | "
              f"{r['meal_p99']} | {'+'.join(map(str, r['cpu_cores']))} | {r['mysql_cores']} | {r['acquire_ms']} | {r['conn_hold_ms']} | {r['pending_max']} |")


if __name__ == "__main__":
    main()
