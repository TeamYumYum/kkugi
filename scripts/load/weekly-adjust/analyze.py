"""X1 결과: 배치 구간(기동 완료~배치 끝 로그)과 그 뒤 평소 구간의 응답 시간 분위수."""

import csv
import json
import sys
from datetime import datetime


def window(log):
    start = end = result = None
    for line in open(log, encoding="utf-8", errors="replace"):
        if not line.startswith("{"):
            continue
        rec = json.loads(line)
        ts = datetime.fromisoformat(rec["@timestamp"]).timestamp()
        if rec["message"].startswith("Started "):
            start = ts
        if "배치를 마쳤다" in rec["message"]:
            end, result = ts, rec["message"]
    if start is None or end is None:
        raise SystemExit(f"{log}: 서버 시작 또는 '배치를 마쳤다' 로그가 없다. run.sh가 끝까지 돌았는지 본다")
    return start, end, result


def pct(xs, p):
    xs = sorted(xs)
    return xs[min(len(xs) - 1, int(round(p / 100 * (len(xs) - 1))))] if xs else None


for c in sys.argv[1:]:
    s, e, result = window(f"app-{c}.log")
    rows = [(float(r["start"]), float(r["ms"]), r["status"]) for r in csv.DictReader(open(f"requests-{c}.csv"))]
    during = [ms for t, ms, _ in rows if t <= e]
    after = [ms for t, ms, _ in rows if t > e + 1]
    fails = sum(1 for _, _, st in rows if st != "200")
    print(f"{c}: 배치 {e - s:.1f}초, {result.split('결과=')[1]}, 실패 응답 {fails}")
    for name, xs in (("배치 중", during), ("평소", after)):
        print(f"  {name}: n={len(xs)} p50={pct(xs,50)} p95={pct(xs,95)} p99={pct(xs,99)} max={max(xs) if xs else None}")
