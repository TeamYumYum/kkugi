"""로컬 측정용 데이터. 개발용 로그인을 켠 백엔드(18080)와 컨테이너 perf-mysql이 떠 있어야 한다. 대상 DB의 식사를 모두 지운다."""
import json,os,urllib.request,subprocess
B="http://127.0.0.1:18080/api/v1"; N=200; DAYS=365
def call(m,p,b=None,t=None):
    h={"Content-Type":"application/json"}
    if t:h["Authorization"]="Bearer "+t
    r=urllib.request.Request(B+p,json.dumps(b).encode() if b is not None else None,h,method=m)
    return json.load(urllib.request.build_opener(urllib.request.ProxyHandler({})).open(r))["data"]
users=[]
for i in range(N):
    d=call("POST","/auth/login/dev",{"email":f"perf-{i}@synthetic.kkugi.test"})
    try: call("POST","/members/me/onboarding",dict(nickname=f"ps{i}",healthGoal="LOSE",gender="MALE",birthDate="1997-01-01",heightCm=173,weightKg=76,activityLevel="LIGHT"),d["accessToken"])
    except urllib.error.HTTPError as e: pass
    users.append(d["accessToken"])
json.dump(users,open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"tokens.json"),"w"))
sql=f"""
SET SESSION cte_max_recursion_depth=100000;
CREATE TABLE IF NOT EXISTS tmp_n(n INT PRIMARY KEY); INSERT IGNORE INTO tmp_n WITH RECURSIVE s AS (SELECT 1 n UNION ALL SELECT n+1 FROM s WHERE n<2000) SELECT n FROM s;
DELETE FROM meal_item; DELETE FROM meal;
INSERT INTO meal(client_uuid,member_id,eaten_at,meal_type,version,created_at,updated_at)
 SELECT UUID(),m.id,DATE_ADD(DATE_SUB(CURDATE(),INTERVAL d.n DAY),INTERVAL 6+h.n*4 HOUR),ELT(h.n,'BREAKFAST','LUNCH','DINNER'),0,NOW(6),NOW(6)
 FROM tmp_n d JOIN tmp_n h ON h.n<=3 JOIN member m WHERE d.n<={DAYS} ORDER BY d.n DESC,h.n,m.id;
INSERT INTO meal_item(meal_id,item_order,food_id,food_name,grams,kcal_per_100g,carbohydrate_g_per_100g,protein_g_per_100g,fat_g_per_100g)
 SELECT x.id,x.o,f.id,f.name,x.g,f.kcal_per_100g,f.carbohydrate_g_per_100g,f.protein_g_per_100g,f.fat_g_per_100g
 FROM (SELECT m.id,i.n-1 o,30+FLOOR(RAND(7)*70) g,1+MOD(m.id*31+i.n*977,4425) fid FROM meal m JOIN tmp_n i ON i.n<=3) x JOIN food f ON f.id=x.fid;
CREATE TABLE IF NOT EXISTS tmp_maxid(v BIGINT); DELETE FROM tmp_maxid; INSERT INTO tmp_maxid SELECT MAX(id) FROM meal;
ANALYZE TABLE meal,meal_item;
SELECT (SELECT COUNT(*) FROM meal),(SELECT COUNT(*) FROM meal_item);
"""
r=subprocess.run(["docker","exec","-i","perf-mysql","mysql","-uroot","-px","nyamnyam"],input=sql,text=True,capture_output=True);print(r.stdout[-400:],r.stderr[-600:])
