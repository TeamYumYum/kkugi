"""Upload only the approved compact result to existing MLflow experiment 2."""
import argparse
import base64
import hashlib
import json
import math
import re
import subprocess
from pathlib import Path

from .evaluation import summarize
from .run_openai import MODEL, VERSION


def compact_result(result):
    split = result.get("split")
    fee_state = (result.get("cost_scope"), result.get("count_pricing_verified"), result.get("count_cost_usd"))
    if not all(k in result for k in ("cost_scope", "count_pricing_verified", "count_cost_usd")) or not (
            (fee_state[0] == "generation_only" and fee_state[1] is False and fee_state[2] is None) or
            (fee_state[0] == "generation_and_free_count" and fee_state[1] is True and fee_state[2] == "0")):
        raise ValueError("missing_or_inconsistent_count_pricing")
    if (result.get("version") != VERSION or result.get("model") != MODEL or
            result.get("mode") != "live" or split not in ("dev", "final") or
            len(result["rows"]) != (40 if split == "dev" else 20)):
        raise ValueError("not_a_complete_live_stage")
    rows = []
    seen = set()
    for r in result["rows"]:
        qid = r["id"]
        if not re.fullmatch(r"GEN-" + split.upper() + r"-\d{2}", qid) or qid in seen:
            raise ValueError("invalid_result_identity")
        seen.add(qid)
        if (r["mode"] != "live" or r["category"] not in ("answerable", "insufficient", "out_of_scope", "injection") or
                r["status"] not in ("answered", "insufficient_evidence", "out_of_scope", "error")):
            raise ValueError("invalid_result_category")
        code = r.get("error_code")
        if code is not None and not re.fullmatch(r"[a-z_]+", code):
            raise ValueError("invalid_error_code")
        if r.get("human_pass") is not None and type(r["human_pass"]) is not bool:
            raise ValueError("invalid_human_judgment")
        row = {k: r[k] for k in ("id", "category", "mode", "status", "human_pass")}
        row["error_code"] = code
        for k in ("input_tokens", "output_tokens", "cached_tokens", "counted_input_tokens", "generation_ms"):
            if k in r:
                if type(r[k]) not in (int, float) or not math.isfinite(r[k]) or r[k] < 0:
                    raise ValueError("invalid_measurement")
                row[k] = r[k]
        rows.append(row)
    expected_ids = {f"GEN-{split.upper()}-{i:02}" for i in range(1, (41 if split == "dev" else 21))}
    if seen != expected_ids:
        raise ValueError("invalid_result_identity")
    return dict(version=VERSION, model=MODEL, mode="live", split=split,
        code_sha256=result["code_sha256"], dataset_manifest_sha256=result["dataset_manifest_sha256"],
        approval_sha256=result["approval_sha256"], readiness_sha256=result["readiness_sha256"],
        generation_attempts=result["generation_attempts"], count_attempts=result["count_attempts"],
        cumulative_cost_upper_usd=result["cumulative_cost_upper_usd"],
        unresolved_reserved_usd=result["unresolved_reserved_usd"], aborted=result["aborted"],
        cost_scope=result["cost_scope"],
        count_pricing_verified=result["count_pricing_verified"],
        count_cost_usd=result["count_cost_usd"],
        human_review_status=result["human_review_status"], billing_reconciled=False,
        rows=rows, summary=summarize(rows))


def log_result(path):
    raw = Path(path).read_bytes()
    compact = compact_result(json.loads(raw))
    artifact = json.dumps(compact, ensure_ascii=False, sort_keys=True).encode()
    fingerprint = hashlib.sha256(artifact).hexdigest()
    # Only a whitelist summary is encoded; prompts, answers, evidence, code and keys are excluded.
    payload = base64.b64encode(artifact).decode("ascii")
    program = r'''
import base64,json,time,urllib.request
base='http://127.0.0.1:5000/api/2.0/mlflow/'
def call(path,data):
    req=urllib.request.Request(base+path,data=json.dumps(data).encode(),headers={'Content-Type':'application/json'},method='POST')
    with urllib.request.urlopen(req,timeout=30) as f:return json.load(f)
r=json.loads(base64.b64decode(PAYLOAD))
existing=call('runs/search',{'experiment_ids':['2'],'filter':"tags.result_sha256 = 'FINGERPRINT'",'max_results':2}).get('runs',[])
if len(existing)>1:raise RuntimeError('ambiguous summary fingerprint')
if existing:
    run=existing[0]['info']
    if run['status']=='FINISHED':
        print(json.dumps({'run_id':run['run_id'],'reused':True}));raise SystemExit(0)
else:
    run=call('runs/create',{'experiment_id':'2','run_name':r['version']+'-'+r['split'],
        'tags':[{'key':'jira_key','value':'S15P31E101-502'},{'key':'result_sha256','value':'FINGERPRINT'},
                {'key':'mode','value':'live'},{'key':'split','value':r['split']},
                {'key':'dataset_version','value':'s4-generation-reviewed-v1'},
                {'key':'experiment_version','value':r['version']}]})['run']['info']
rid=run['run_id'];now=int(time.time()*1000)
values={'generation_attempts':r['generation_attempts'],'count_attempts':r['count_attempts'],
        'cumulative_cost_upper_usd':float(r['cumulative_cost_upper_usd']),
        'unresolved_reserved_usd':float(r['unresolved_reserved_usd'])}
for cat,summary in r['summary'].items():
    for k in ('total','human_reviewed','human_pass','quality_rate'):
        if summary[k] is not None:values[cat+'_'+k]=summary[k]
    for k,v in summary['statuses'].items():values[cat+'_status_'+k]=v
params={k:str(r[k]) for k in ('model','code_sha256','dataset_manifest_sha256','approval_sha256',
    'readiness_sha256','human_review_status','billing_reconciled','cost_scope','count_pricing_verified','count_cost_usd')}
call('runs/log-batch',{'run_id':rid,'metrics':[{'key':k,'value':v,'timestamp':now,'step':0} for k,v in values.items()],
    'params':[{'key':k,'value':v} for k,v in params.items()]})
uri=run['artifact_uri']
if not uri.startswith('mlflow-artifacts:/'):raise RuntimeError('unexpected artifact scheme')
target='http://127.0.0.1:5000/api/2.0/mlflow-artifacts/artifacts/'+uri.split(':/',1)[1].lstrip('/')+'/evaluation-summary.json'
req=urllib.request.Request(target,data=base64.b64decode(PAYLOAD),headers={'Content-Type':'application/json'},method='PUT')
with urllib.request.urlopen(req,timeout=30) as f:f.read()
call('runs/update',{'run_id':rid,'status':'FINISHED','end_time':int(time.time()*1000)})
print(json.dumps({'run_id':rid,'reused':False}))
'''.replace("PAYLOAD", repr(payload)).replace("FINGERPRINT", fingerprint)
    response = subprocess.run(["ssh", "-T", "-o", "BatchMode=yes", "-o", "ConnectTimeout=8", "kkugi-data", "python3 -"],
        input=program, text=True, capture_output=True, check=True)
    receipt = json.loads(response.stdout)
    receipt_path = Path(path).with_suffix(".mlflow.json")
    if receipt_path.exists():
        if json.loads(receipt_path.read_text())['run_id'] != receipt['run_id']:
            raise ValueError("preserving_mlflow_receipt")
    else:
        with receipt_path.open("x", encoding="utf-8") as f:
            json.dump(receipt, f, indent=2)
    return receipt


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("result", type=Path)
    print(json.dumps(log_result(p.parse_args().result)))
