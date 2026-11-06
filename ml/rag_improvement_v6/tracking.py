"""Whitelist technical measurements; never send questions, answers, evidence or secrets."""
import base64
import json
import re
import subprocess
from decimal import Decimal
from pathlib import Path

from ai.app.services.rag_evidence import digest
from .experiment import VERSION, CONDITIONS, DIAGNOSTIC_IDS, PROBE_IDS, file_hash, old, read, save


def compact(result, condition, repeat):
    if result.get("version") != VERSION or result.get("mode") != "live" or result.get("model") != old.MODEL:
        raise ValueError("not_live_v6")
    stage = result["stage"]
    if stage not in ("id_pilot", "diagnostic", "scope_probe", "regression", "confirmation"):
        raise ValueError("invalid_stage")
    expected_size = {"id_pilot":72, "diagnostic": 144, "scope_probe":30, "regression": 120, "confirmation": 20}[stage]
    if len(result["rows"]) != expected_size:
        raise ValueError("incomplete_stage")
    selected=result.get("selected_candidate")
    if stage in ("regression","confirmation") and selected not in ("R2","R3"):
        raise ValueError("invalid_candidate")
    expected_conditions = ({"O","A"} if stage=="id_pilot" else set(CONDITIONS) if stage=="diagnostic" else {"I2","I3"} if stage=="scope_probe"
                           else {"R0",selected} if stage=="regression" else {selected})
    if {r["condition"] for r in result["rows"]} != expected_conditions:
        raise ValueError("invalid_conditions")
    if type(repeat) is not int or repeat not in ((1,2,3) if stage in ("id_pilot","diagnostic","scope_probe") else (1,)):
        raise ValueError("invalid_repeat")
    for k in ("code_sha256", "review_manifest_sha256", "readiness_sha256", "approval_sha256",
              "approved_draft_sha256", "scope_policy_sha256", "rubric_sha256", "representation_code_sha256"):
        if not re.fullmatch(r"[a-f0-9]{64}", result[k]):
            raise ValueError("invalid_hash")
    if condition not in expected_conditions:
        raise ValueError("invalid_condition")
    rows = []
    for r in result["rows"]:
        if r["condition"] != condition or r.get("repeat") != repeat:
            continue
        if (not re.fullmatch(r"GEN-(?:DEV|FINAL|V2-CHECK)-\d{2}", r["id"]) or
                not re.fullmatch(r"[a-f0-9]{64}", r.get("prompt_sha256", "")) or
                r.get("human_pass") is not None or
                r["status"] not in ("answered", "insufficient_evidence", "out_of_scope", "error") or
                r["expected_status"] not in ("answered", "insufficient_evidence", "out_of_scope")):
            raise ValueError("invalid_row")
        route=r.get("local_route")
        if route not in (None,"scope_gate","zero_evidence") or type(r.get("external_generation_call")) is not bool:
            raise ValueError("invalid_route")
        row = {k:r[k] for k in ("id", "status", "expected_status", "human_pass", "external_generation_call")}
        row["local_route"]=route
        row["error_code"]=r.get("error_code")
        row["id_validation_pass"]=r.get("id_validation_pass")
        row["state_relationship_pass"]=r.get("state_relationship_pass")
        row["request_binding"]=r.get("request_binding")
        row["cost_upper_usd"]=r.get("cost_upper_usd")
        if row["cost_upper_usd"] is not None:
            amount=Decimal(row["cost_upper_usd"])
            if not amount.is_finite() or not 0 <= amount <= Decimal('0.3036'):
                raise ValueError("invalid_cost")
        if row["request_binding"] is not None:
            if set(row["request_binding"])!={"payload_sha256","allowed_ids_sha256","schema_sha256","mapping_sha256","id_method"}:
                raise ValueError("invalid_request_binding")
            if any(not re.fullmatch(r"[a-f0-9]{64}",v) for k,v in row["request_binding"].items() if k!='id_method'):
                raise ValueError("invalid_request_hash")
            if row['request_binding']['id_method'] not in ('O','A'):
                raise ValueError("invalid_id_method")
        if row['error_code'] not in (None,'not_executed_after_abort','execution_stopped'):
            raise ValueError("invalid_error_code")
        for key in ("input_tokens", "output_tokens", "generation_ms", "pipeline_ms", "request_bytes"):
            if key in r:
                if type(r[key]) not in (int,float) or not 0 <= r[key] < 1e10:
                    raise ValueError("invalid_measurement")
                row[key] = r[key]
        rows.append(row)
    if not rows or len({r["id"] for r in rows}) != len(rows):
        raise ValueError("missing_or_duplicate_rows")
    expected_ids = (set(DIAGNOSTIC_IDS) if stage in ("id_pilot","diagnostic") else set(PROBE_IDS) if stage=="scope_probe" else
        ({f"GEN-DEV-{i:02}" for i in range(1,41)} | {f"GEN-FINAL-{i:02}" for i in range(1,21)}
         if stage == "regression" else {f"GEN-V2-CHECK-{i:02}" for i in range(1,21)}))
    if {r["id"] for r in rows} != expected_ids:
        raise ValueError("invalid_case_identity")
    role="model_scope_probe" if stage=="scope_probe" else "pipeline"
    if result.get("execution_role")!=role:
        raise ValueError("invalid_role")
    return dict(version=VERSION, stage=stage, condition=condition, repeat=repeat, model=old.MODEL,
        aborted=result["aborted"],id_method=condition if stage=="id_pilot" else result["selected_id_method"],
        execution_role=role,representation="E1" if stage=="id_pilot" or condition in ("R1","R3") else "E0",
        representation_code_sha256=result["representation_code_sha256"],
        prompt_sha256=next(r["prompt_sha256"] for r in result["rows"] if r["condition"]==condition and r["repeat"]==repeat),
        approved_draft_sha256=result["approved_draft_sha256"], scope_policy_sha256=result["scope_policy_sha256"],
        rubric_sha256=result["rubric_sha256"],
        code_sha256=result["code_sha256"], review_manifest_sha256=result["review_manifest_sha256"],
        readiness_sha256=result["readiness_sha256"], approval_sha256=result["approval_sha256"],
        cost_scope="generation_only", count_pricing_verified=False, count_cost_usd=None,
        human_review_status="pending", independent_unseen_set=False, rows=rows)


def log_result(path):
    result = read(path)
    receipts = []
    for condition,repeat in sorted({(r["condition"],r["repeat"]) for r in result["rows"]}):
        value = compact(result,condition,repeat)
        fingerprint = digest(value)
        payload = base64.b64encode(json.dumps(value,ensure_ascii=False).encode()).decode()
        # Server is only reached via the existing SSH alias; no public MLflow endpoint.
        program = '''
import base64,json,time,urllib.request
data=json.loads(base64.b64decode(PAYLOAD))
def call(path,value):
 req=urllib.request.Request('http://127.0.0.1:5000/api/2.0/mlflow/'+path,data=json.dumps(value).encode(),headers={'Content-Type':'application/json'},method='POST')
 with urllib.request.urlopen(req,timeout=30) as f:return json.load(f)
found=call('runs/search',{'experiment_ids':['2'],'filter':"tags.result_sha256 = 'FINGERPRINT'",'max_results':2}).get('runs',[])
if len(found)>1:raise ValueError('duplicate fingerprint')
if found:
 run=found[0]['info']
 if run['status'] in ('FINISHED','FAILED'):
  print(json.dumps({'run_id':run['run_id'],'reused':True}));raise SystemExit(0)
else:
 run=call('runs/create',{'experiment_id':'2','run_name':data['version']+'-'+data['stage']+'-'+data['condition']+'-R'+str(data['repeat']),'tags':[{'key':k,'value':v} for k,v in {'jira_key':'S15P31E101-502','result_sha256':'FINGERPRINT','experiment_version':data['version'],'stage':data['stage'],'condition':data['condition'],'repeat':str(data['repeat']),'execution_role':data['execution_role'],'representation':data['representation'],'dataset_exposure':'author_exposed','id_method':data['id_method'],'mode':'live'}.items()]})['run']['info']
now=int(time.time()*1000)
rows=data['rows'];metrics={'cases':len(rows),'status_matches':sum(r['status']==r['expected_status'] for r in rows),'technical_errors':sum(r['error_code']=='execution_stopped' for r in rows),'not_executed':sum(r['error_code']=='not_executed_after_abort' for r in rows),'completed':sum(r['error_code'] is None for r in rows),'valid_id_responses':sum(r['id_validation_pass'] is True for r in rows),'valid_state_responses':sum(r['state_relationship_pass'] is True for r in rows),'input_tokens':sum(r.get('input_tokens',0) for r in rows),'output_tokens':sum(r.get('output_tokens',0) for r in rows)}
metrics.update(generation_cost_upper_usd=sum(float(r.get('cost_upper_usd') or 0) for r in rows),unresolved_cost_rows=sum(r.get('cost_upper_usd') is None for r in rows),actual_generation_calls=sum(r['external_generation_call'] for r in rows),local_scope_returns=sum(r['local_route']=='scope_gate' for r in rows),zero_evidence_returns=sum(r['local_route']=='zero_evidence' for r in rows))
params={k:str(v) for k,v in data.items() if k!='rows'}
call('runs/log-batch',{'run_id':run['run_id'],'metrics':[{'key':k,'value':v,'step':0,'timestamp':now} for k,v in metrics.items()],'params':[{'key':k,'value':v} for k,v in params.items()]})
uri=run['artifact_uri']
if not uri.startswith('mlflow-artifacts:/'):raise ValueError('artifact scheme')
url='http://127.0.0.1:5000/api/2.0/mlflow-artifacts/artifacts/'+uri.split(':/',1)[1].lstrip('/')+'/evaluation-summary.json'
req=urllib.request.Request(url,data=base64.b64decode(PAYLOAD),headers={'Content-Type':'application/json'},method='PUT')
with urllib.request.urlopen(req,timeout=30) as f:f.read()
with urllib.request.urlopen(url,timeout=30) as f:
 if f.read()!=base64.b64decode(PAYLOAD):raise ValueError('artifact verification failed')
call('runs/update',{'run_id':run['run_id'],'status':'FAILED' if data['aborted'] else 'FINISHED','end_time':int(time.time()*1000)})
print(json.dumps({'run_id':run['run_id'],'reused':False}))
'''.replace("PAYLOAD",repr(payload)).replace("FINGERPRINT",fingerprint)
        response = subprocess.run(["ssh","-T","-o","BatchMode=yes","-o","ConnectTimeout=8","kkugi-data","python3 -"],
            input=program,text=True,capture_output=True,check=True)
        receipts.append(dict(condition=condition,repeat=repeat,**json.loads(response.stdout)))
    receipt_path = Path(path).with_suffix('.mlflow.json')
    if not receipt_path.exists():
        save(receipt_path,dict(result_sha256=file_hash(path),receipts=receipts))
    return receipts


if __name__ == '__main__':
    import argparse
    p=argparse.ArgumentParser();p.add_argument('result',type=Path)
    print(json.dumps(log_result(p.parse_args().result)))
