"""raw/*/result.json을 모아 raw/summary.json을 만들고 회차별 표를 출력한다. 사용법: python summarize.py"""
import glob
import json
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))


def note(r, name, key):
    for e in r["events"]:
        if e["name"] == name:
            m = re.search(key + r"=(\S+)", e["note"])
            if m:
                return m.group(1)
    return None


def main():
    rows = []
    for path in sorted(glob.glob(os.path.join(HERE, "raw", "*", "result.json"))):
        r = json.load(open(path, encoding="utf-8"))
        c, m, ai, lg = r["consistency"], r["meal"], r["ai"], r["legacy"]
        handoff = []
        h = r["handoff"]
        for block in ([h] if isinstance(h, dict) else (h or [])):
            for j in block.get("jobs") or []:
                handoff.append({"kind": j["kind"], "ms": j.get("ms_from_stop", j.get("finished_ms_from_stop"))})
        by_op = r["by_op"]
        rows.append({
            "name": r["name"],
            "meal_count": m["count"], "meal_5xx": m["5xx"], "meal_502": m["502"], "meal_503": m["503"],
            "meal_conn_err": m["connection_error"], "meal_p99_pre": m["p99_pre_ms"], "meal_p99_event": m["p99_event_ms"],
            "meal_over_2s": m["count_over_2s"],
            "job_post": by_op.get("job_post", {}).get("status"), "job_get": by_op.get("job_get", {}).get("status"),
            "legacy": lg["status"], "legacy_no_response": lg["no_response"],
            "jobs": c["by_status"], "remaining": c["remaining_pending_running"],
            "succeeded_without_rec": c["succeeded_without_recommendation"],
            "rec_multi_job": c["recommendation_linked_to_multiple_jobs"],
            "rec_without_job_new_only": c["recommendations_without_job_in_new_only_window"],
            "rec_without_job_all": c["recommendations_without_job"],
            "registered_missing": c["registered_missing_in_db"], "registered_not_finished": c["registered_not_finished"],
            "failure_codes": c["failure_codes"],
            "attempts_sum": c["attempts_sum"], "ai_calls": ai["calls_by_version"], "ai_outcomes": ai["outcomes"],
            "handoff": handoff,
            "stop_ms": [s["note"] for s in r["stops"]],
            "stop_segments_meal": {k: v["meal"] for k, v in (r.get("stop_segments") or {}).items()} or None,
            "old_slot_upstream": {k: v for k, v in (r.get("old_slot_upstream") or {}).items() if k != "requests"} or None,
        })
    json.dump(rows, open(os.path.join(HERE, "raw", "summary.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    for x in rows:
        print(json.dumps(x, ensure_ascii=False))


if __name__ == "__main__":
    main()
