import re,sys,time,urllib.request,json
out=open(sys.argv[1],'w');t0=time.time()
W={'hikaricp_connections_active':'active','hikaricp_connections_pending':'pending','hikaricp_connections_timeout_total':'timeout'}
while True:
    r={'t':round(time.time()-t0,2)}
    try:
        for l in urllib.request.urlopen('http://127.0.0.1:8081/actuator/prometheus',timeout=5).read().decode().splitlines():
            n=re.split(r'[{ ]',l,maxsplit=1)[0]
            if n in W: r[W[n]]=float(l.rsplit(' ',1)[1])
            if n=='executor_queued_tasks' and 'name="eventExecutor"' in l: r['queue']=float(l.rsplit(' ',1)[1])
    except Exception as e: r['err']=str(e)
    out.write(json.dumps(r)+'\n');out.flush();time.sleep(.25)
