import ast
import hashlib
from pathlib import Path
import subprocess
import sys

PACKAGE=Path(__file__).resolve().parents[1]/'food_scoring'


def test_no_legacy_or_io_model_dependency():
    prohibited={'PIL','onnx','onnxruntime','torch','mlflow','photo_meal','gate','classifier_runtime','eval_classifier','latency','socket','requests','subprocess','pathlib','os'}
    for path in PACKAGE.glob('*.py'):
        tree=ast.parse(path.read_text(encoding='utf-8'))
        for node in ast.walk(tree):
            if isinstance(node,ast.Import): assert not any(x.name.split('.')[0] in prohibited for x in node.names)
            if isinstance(node,ast.ImportFrom) and not node.level:
                assert (node.module or '').split('.')[0] not in prohibited
    # Fresh interpreter: import isolation is independent of pytest's loaded ML modules.
    script='''
import sys,builtins,socket
from ml.evaluation.food_scoring.engine import evaluate_runs
from ml.evaluation.food_scoring.records import Definition,Run,Photo,Truth,Slot,Request,Event,Receipt
assert not any(x in sys.modules for x in ('torch','PIL','onnx','onnxruntime','mlflow','photo_meal'))
def blocked(*args,**kwargs): raise AssertionError('IO requested')
builtins.open=blocked; socket.socket=blocked
class Sink:
 def header(self,h): return h
 def batch(self,b):
  self.rows.extend(b.draws)
  return Receipt(b.number,len(b.draws),b.draws[0],b.draws[-1],b.digest)
 def footer(self,f): return f
 def __init__(self): self.rows=[]
d=Definition(('A','B'),('A',),('B',))
p=Photo('p','c',1,1,(Truth('g','g',(0,0,1,1),'A'),))
q=Request('r','p',events=(Event(1,1,'success',(Slot((0,0,1,1),('A',)),)),))
r=Run('m','pre',('v',),(p,),(q,),(('r','p','synthetic-c1'),))
s=Sink(); result=evaluate_runs(d,(r,),s)
assert result.status=='complete' and len(s.rows)==10000
'''
    result=subprocess.run([sys.executable,'-c',script],capture_output=True,text=True,check=False)
    assert result.returncode==0,result.stdout+result.stderr


def test_existing_evaluation_contracts_unchanged():
    # Captured pristine tracked versions at S05 start; no git/network operations in tests.
    hashes={
        'gate.py': '828cf8ef1b16643ffd0d998d382e34c92920c61dcce21839e9488a7c87653687',
        'eval_classifier.py': '14769d8988e612431420001830390b934ee006490e2de331fa989c3f65f9ee5b',
        'classifier_runtime.py': '2b84de6c19a1865aef2800bea02030383a40a57d3d6f782d497ba8bd1cd76a83',
        'latency.py': '1b9ba822bd9ef2aa7cb60488b4ac86d753fd14bcac9b6fcb7accb27697a4a7a4',
        'conftest.py': 'e5ad1bc94e3ce70bfe1b1b9a95aa0fa6edde8b6ab1caece87273980198b80c13',
        'photo_meal/scoring.py': '4a63b517c4605327754b138f4201313f2eb938a5897a726d3bfadaa49f36f4b8',
        'photo_meal/dataset.py': '80a3f6d73205ff9a427539355145b970401d975f573a1714d9ca2b80a92ce270',
        'photo_meal/score.py': '2474eac8533edb5e16c87dfd4ded90ef5aa7f96d7c90b1876ea21a216e4f8112',
    }
    for relative,digest in hashes.items():
        path=PACKAGE.parent/relative
        assert hashlib.sha256(path.read_bytes()).hexdigest()==digest
    assert 'scope: str = "synthetic-only"' in (PACKAGE/'records.py').read_text(encoding='utf-8')
