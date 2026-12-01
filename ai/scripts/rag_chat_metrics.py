"""Aggregate chat_request_metrics log lines per v2 chat path (S15P31E101-823).

Reads ai service logs (files or stdin), keeps the chat_request_metrics JSON lines whatever prefix the
logger or docker compose put in front of them, and prints for each path: request count, p50/p95 latency,
error rate and codes, fallback rate, zero-evidence rate (requests whose retrieval ran and kept no document
at cosine >= 0.857), route and status distribution, and token totals. When both legacy and lcel are present
it also prints lcel minus legacy for the rollout criteria (docs/operations/runbooks/rag-lcel-rollout.md).

  docker compose -f infra/docker-compose.yml logs --no-color --since 24h ai | python ai/scripts/rag_chat_metrics.py
  python ai/scripts/rag_chat_metrics.py ai.log --json

Groups default to the path the rollout selected, so an lcel request answered by the legacy fallback still
counts against lcel. --group orchestrator groups by the path that actually answered.
"""
from __future__ import annotations

import argparse
from collections import Counter
import json
import math
import sys

EVENT = "chat_request_metrics"
_DECODER = json.JSONDecoder()
_ORDER = ("legacy", "lcel", "mock")


def parse(lines):
    """chat_request_metrics objects from raw log lines; other lines and broken JSON are skipped."""
    for line in lines:
        start = line.find("{")
        while start != -1:
            try:
                value, _ = _DECODER.raw_decode(line, start)
            except ValueError:
                value = None
            if isinstance(value, dict) and value.get("event") == EVENT:
                yield value
                break
            start = line.find("{", start + 1)


def percentile(values, p):
    """Nearest-rank percentile; None for no values."""
    if not values:
        return None
    ordered = sorted(values)
    return ordered[max(0, math.ceil(p / 100 * len(ordered)) - 1)]


def _rate(part, whole):
    return round(part / whole, 4) if whole else None


def summarize_group(records):
    n = len(records)
    latencies = [r["latencyMs"] for r in records if isinstance(r.get("latencyMs"), (int, float))]
    errors = Counter(r.get("errorType") or "unknown" for r in records if r.get("outcome") == "error")
    retrieved = [r for r in records if r.get("zeroEvidence") is not None]
    zero = sum(1 for r in retrieved if r["zeroEvidence"])
    fallbacks = sum(1 for r in records if r.get("fallback"))
    reported = [r for r in records if r.get("inputTokens") is not None or r.get("outputTokens") is not None]
    tokens_in = sum(r.get("inputTokens") or 0 for r in reported)
    tokens_out = sum(r.get("outputTokens") or 0 for r in reported)
    return dict(
        requests=n,
        latencyMs=dict(p50=percentile(latencies, 50), p95=percentile(latencies, 95), max=max(latencies, default=None)),
        errorRate=_rate(sum(errors.values()), n), errors=dict(errors.most_common()),
        fallbackRate=_rate(fallbacks, n), fallbacks=fallbacks,
        fallbackErrors=dict(Counter(r.get("fallbackError") for r in records if r.get("fallback")).most_common()),
        zeroEvidenceRate=_rate(zero, len(retrieved)), retrievalRan=len(retrieved), zeroEvidence=zero,
        repairRate=_rate(sum(1 for r in records if r.get("repairAttempted")), n),
        routes=dict(Counter(r.get("route") for r in records).most_common()),
        statuses=dict(Counter(r.get("status") or "error" for r in records).most_common()),
        tokens=dict(llmCalls=sum(r.get("llmCalls") or 0 for r in records), input=tokens_in, output=tokens_out,
                    requestsReporting=len(reported),
                    avgPerRequest=round((tokens_in + tokens_out) / len(reported), 1) if reported else None),
        models=dict(Counter(f'{r.get("provider")}/{r.get("model")}' for r in records).most_common()),
    )


def summarize(records, group="selected"):
    groups = {}
    for record in records:
        groups.setdefault(record.get(group) or "unknown", []).append(record)
    names = sorted(groups, key=lambda name: (_ORDER.index(name) if name in _ORDER else len(_ORDER), name))
    result = dict(group=group, paths={name: summarize_group(groups[name]) for name in names})
    legacy, lcel = result["paths"].get("legacy"), result["paths"].get("lcel")
    if legacy and lcel:
        def delta(get):
            a, b = get(lcel), get(legacy)
            return None if a is None or b is None else round(a - b, 4)
        result["lcelMinusLegacy"] = dict(
            p95LatencyMs=delta(lambda s: s["latencyMs"]["p95"]),
            p50LatencyMs=delta(lambda s: s["latencyMs"]["p50"]),
            errorRate=delta(lambda s: s["errorRate"]),
            zeroEvidenceRate=delta(lambda s: s["zeroEvidenceRate"]),
            avgTokensPerRequest=delta(lambda s: s["tokens"]["avgPerRequest"]),
        )
    return result


def _pct(value):
    return "-" if value is None else f"{value * 100:.1f}%"


def _dist(counts, total):
    return ", ".join(f"{k} {v} ({v / total * 100:.0f}%)" for k, v in counts.items()) if total else "-"


def render(summary):
    out = [f"chat_request_metrics by {summary['group']}"]
    if not summary["paths"]:
        return "\n".join(out + ["(no chat_request_metrics lines)"])
    for name, s in summary["paths"].items():
        lat, tok, n = s["latencyMs"], s["tokens"], s["requests"]
        out += [
            "",
            f"[{name}] requests {n}",
            f"  latency ms      p50 {lat['p50']}  p95 {lat['p95']}  max {lat['max']}",
            f"  error rate      {_pct(s['errorRate'])}" + (f"  {s['errors']}" if s["errors"] else ""),
            f"  fallback rate   {_pct(s['fallbackRate'])}" + (f"  {s['fallbackErrors']}" if s["fallbacks"] else ""),
            f"  zero evidence   {_pct(s['zeroEvidenceRate'])}  ({s['zeroEvidence']}/{s['retrievalRan']} with retrieval)",
            f"  repair rate     {_pct(s['repairRate'])}",
            f"  routes          {_dist(s['routes'], n)}",
            f"  statuses        {_dist(s['statuses'], n)}",
            f"  tokens          calls {tok['llmCalls']}  in {tok['input']}  out {tok['output']}  "
            f"avg/request {tok['avgPerRequest']}  ({tok['requestsReporting']}/{n} reporting)",
            f"  models          {s['models']}",
        ]
    if delta := summary.get("lcelMinusLegacy"):
        out += ["", "lcel - legacy",
                f"  p95 latency ms  {delta['p95LatencyMs']}   p50 latency ms {delta['p50LatencyMs']}",
                f"  error rate      {_pct(delta['errorRate'])}   zero evidence {_pct(delta['zeroEvidenceRate'])}",
                f"  avg tokens      {delta['avgTokensPerRequest']}"]
    return "\n".join(out)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("logs", nargs="*", help="log files; stdin when omitted")
    parser.add_argument("--group", choices=("selected", "orchestrator"), default="selected")
    parser.add_argument("--json", action="store_true", help="print the summary as JSON")
    args = parser.parse_args(argv)
    if args.logs:
        records = []
        for path in args.logs:
            with open(path, encoding="utf-8", errors="replace") as handle:
                records.extend(parse(handle))
    else:
        records = list(parse(sys.stdin))
    summary = summarize(records, args.group)
    print(json.dumps(summary, ensure_ascii=False, indent=2) if args.json else render(summary))
    return 0


if __name__ == "__main__":
    sys.exit(main())
