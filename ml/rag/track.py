"""Log an existing result to the existing MLflow server through the approved SSH alias."""
import argparse
import base64
import hashlib
import json
import subprocess
from pathlib import Path


def log_result(path):
    raw = path.read_bytes()
    result = json.loads(raw)
    payload = base64.b64encode(raw).decode('ascii')
    fingerprint = hashlib.sha256(raw).hexdigest()
    # No credentials or shell interpolation: Python source is sent on stdin.
    program = '''
import base64,json,time,urllib.request
base='http://127.0.0.1:5000/api/2.0/mlflow/'
def call(path,data):
 req=urllib.request.Request(base+path,data=json.dumps(data).encode(),headers={'Content-Type':'application/json'},method='POST')
 with urllib.request.urlopen(req,timeout=30) as response:return json.load(response)
raw=base64.b64decode(PAYLOAD)
r=json.loads(raw)
version_fields=('dataset_version','scorer_version','condition','suite_hash','scorer_hash',
 'experiment_version','experiment_variant','chunk_policy','chunk_size','overlap','per_doc_cap',
 'candidate_count','config_hash','index_hash','overlap_target')
existing=call('runs/search',{'experiment_ids':['2'],'filter':"tags.result_sha256 = 'FINGERPRINT'",'max_results':10}).get('runs',[])
if existing:
 if len(existing)!=1:raise RuntimeError('Ambiguous result fingerprint')
 run=existing[0]['info']
 if run['status']=='FINISHED':
  print(json.dumps({'run_id':run['run_id'],'reused':True}));raise SystemExit(0)
 call('runs/update',{'run_id':run['run_id'],'status':'RUNNING'})
else:
 version=r.get('experiment_version',r.get('dataset_version','s1-v1'));condition=r.get('condition','original')
 run=call('runs/create',{'experiment_id':'2','run_name':version+'-'+r.get('experiment_variant','base')+'-'+condition+'-'+r['alias']+'-round-'+str(r['round']),
  'tags':[{'key':'jira_key','value':'S15P31E101-445'},{'key':'result_sha256','value':'FINGERPRINT'},
  {'key':'split','value':r.get('split','dev')},{'key':'code_tree_hash','value':r['code_tree_hash']}]+
  [{'key':k,'value':str(r.get(k,''))} for k in version_fields]})['run']['info']
rid=run['run_id'];now=int(run.get('start_time') or time.time()*1000)
values={**{k:v for k,v in r['metrics'].items() if v is not None},'p50_ms':r['total_ms']['p50'],
 'p95_ms':r['total_ms']['p95'],'peak_process_bytes':r['peak_process_bytes'],'loading_seconds':r['loading_seconds'],
 'document_embedding_seconds':r['document_embedding_seconds'],'index_bytes':r['index_bytes']}
if 'overlap_statistics' in r:
 summary=r['overlap_statistics']['summary']
 values.update({'overlap_'+k:summary[k] for k in ('count','minimum','median','maximum','capacity_reduced')})
 values.update({'overlap_'+k:v for k,v in summary['counts'].items()})
call('runs/log-batch',{'run_id':rid,'metrics':[{'key':k.replace('@','_at_'),'value':v,'timestamp':now,'step':0} for k,v in values.items()],
 'params':[{'key':k,'value':str(v)} for k,v in {**r['model'],'dataset_hash':r['dataset_hash'],
 'queries_hash':r['queries_hash'],'chunks_hash':r['chunks_hash'],'threads':r['threads'],'dtype':r['dtype'],
 'versions':json.dumps(r['versions']),'git_head':r['git_head'],'answerable':r['answerable'],'excluded':r['excluded'],
 **{k:r.get(k,'') for k in version_fields}}.items()]})
uri=run['artifact_uri']
if not uri.startswith('mlflow-artifacts:/'):raise RuntimeError('Unexpected artifact scheme')
target='http://127.0.0.1:5000/api/2.0/mlflow-artifacts/artifacts/'+uri.split(':/',1)[1].lstrip('/')+'/result.json'
with urllib.request.urlopen(urllib.request.Request(target,data=raw,method='PUT',headers={'Content-Type':'application/json'}),timeout=30) as response: response.read()
call('runs/update',{'run_id':rid,'status':'FINISHED','end_time':int(time.time()*1000)})
print(json.dumps({'run_id':rid,'reused':False}))
'''.replace('PAYLOAD', repr(payload)).replace('FINGERPRINT', fingerprint)
    response = subprocess.run(['ssh', '-T', '-o', 'BatchMode=yes', '-o', 'ConnectTimeout=8', 'kkugi-data', 'python3 -'],
                              input=program, text=True, capture_output=True, check=True)
    receipt = json.loads(response.stdout)
    path.with_suffix('.mlflow.json').write_text(json.dumps(receipt, indent=2), encoding='utf-8')
    print(json.dumps(receipt))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('result', type=Path)
    log_result(parser.parse_args().result)
