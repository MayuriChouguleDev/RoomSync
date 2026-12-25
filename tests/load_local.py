"""Loopback only. Six independent sessions on an isolated H2 instance."""
from pathlib import Path
import tempfile, os, subprocess, urllib.request, urllib.error, urllib.parse, time, socket, secrets, json
jar=Path("target/roomsync-2.0.0-exec.jar").resolve()
with socket.socket() as sock:
    sock.bind(("127.0.0.1",0))
    port=str(sock.getsockname()[1])
url="http://127.0.0.1:"+port
env=dict(os.environ,DB_JDBC_URL="jdbc:h2:mem:mail;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
         ROOMSYNC_ENV="development",ADMIN_EMAIL="",ADMIN_PASSWORD="",DEV_MAILBOX="false",
         REQUIRE_EMAIL_VERIFICATION="false",DEMO_ENABLED="false",BILLING_MODE="disabled",DB_USERNAME="sa",
         DB_PASSWORD="",PUBLIC_URL=url,BIND_ADDRESS="127.0.0.1",PORT=port,PHOTO_S3_BUCKET="",PHOTO_VOLUME="",MAIL_FROM="",RESEND_API_KEY="")
client=urllib.request.build_opener(urllib.request.HTTPCookieProcessor())
def call(path,data=None,status=200,csrf=""):
    req=urllib.request.Request(url+"/api/"+path,None if data is None else json.dumps(data).encode(),
         {"Content-Type":"application/json","Origin":url,"X-CSRF-Token":csrf})
    try:res=client.open(req,timeout=8)
    except urllib.error.HTTPError as error:res=error
    assert res.status==status,(path,res.status)
    return json.loads(res.read() or b"{}")
with tempfile.TemporaryDirectory() as cwd:
    proc=subprocess.Popen([str(Path(os.environ["JAVA_HOME"])/"bin"/"java") if os.getenv("JAVA_HOME") else "java","-jar",str(jar)],cwd=cwd,env=env,stdout=subprocess.DEVNULL)
    try:
        for _ in range(100):
            if proc.poll()!=None:raise RuntimeError("Startup failure")
            try:call("health");break
            except OSError:time.sleep(.5)
        import concurrent.futures,threading
        start=threading.Barrier(6, timeout=30)
        def worker(number):
            client=urllib.request.build_opener(urllib.request.HTTPCookieProcessor())
            data=dict(name=f"Tester {number}",email=f"load{number}@example.test",password=secrets.token_urlsafe(20),acceptTerms=True)
            req=urllib.request.Request(url+"/api/auth/register",json.dumps(data).encode(),{"Content-Type":"application/json","Origin":url})
            with client.open(req,timeout=15) as response:assert response.status==200
            start.wait()
            times=[]
            deadline=time.monotonic()+60
            while time.monotonic()<deadline:
                before=time.monotonic()
                path=["rooms","connections","visits"][len(times)%3]
                with client.open(url+"/api/"+path,timeout=8) as res:
                    assert res.status==200 and json.load(res)==[],path
                times.append((time.monotonic()-before)*1000)
                time.sleep(.08)
            return times
        with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
            times=sorted(sum(pool.map(worker,range(6)),[]))
        print(len(times),"successful reads, p95 ms",round(times[int(len(times)*.95)],2),flush=True)
    finally:
        proc.terminate()
        proc.wait(timeout=15)
