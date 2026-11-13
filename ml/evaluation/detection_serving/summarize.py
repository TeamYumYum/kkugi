import json,sys
rows=json.load(open(sys.argv[1]))
models=[]
[models.append(r["model"]) for r in rows if r["model"] not in models]
for m in models:
    for cap in (4,6,8):
        ok=[r for r in rows if r["model"]==m and r["cap"]==cap and r["over_mean"]<=1.0 and r["over3_frac"]<=0.10]
        ok.sort(key=lambda r:(-r["recall"],r["over_mean"],-r["thr"],r["post"]))
        best=ok[0] if ok else None
        print(m,"cap",cap,"best under C3:",best and {k:best[k] for k in ("thr","post","recall","over_mean","over3_frac","boxes_mean","zero_frac")})
    for post in ("P0","P1","P2"):
        r=[x for x in rows if x["model"]==m and x["cap"]==6 and x["post"]==post and x["thr"]==0.10][0]
        print("   thr0.10",post,"cap6",r["recall"],r["over_mean"],r["over3_frac"])
