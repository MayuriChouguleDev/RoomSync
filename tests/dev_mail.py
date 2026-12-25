"""Exercise real token issuance against the opt-in local outbox and a process-private database."""
from pathlib import Path
import tempfile, os, subprocess, urllib.request, urllib.error, urllib.parse, time, socket, secrets, json
jar=Path("target/roomsync-2.0.0-exec.jar").resolve()
with socket.socket() as sock:
    sock.bind(("127.0.0.1",0))
    port=str(sock.getsockname()[1])
url="http://127.0.0.1:"+port
env=dict(os.environ,DB_JDBC_URL="jdbc:h2:mem:mail;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
         ROOMSYNC_ENV="development",ADMIN_EMAIL="",ADMIN_PASSWORD="",DEV_MAILBOX="true",
         REQUIRE_EMAIL_VERIFICATION="true",DEMO_ENABLED="false",BILLING_MODE="disabled",DB_USERNAME="sa",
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
        def token(key):
            messages=list((Path(cwd)/"data/dev-mail").glob("*.txt"))
            links=[urllib.parse.parse_qs(urllib.parse.urlparse(p.read_text().splitlines()[1]).query) for p in messages]
            values=[link[key][0] for link in links if key in link]
            assert len(values)==1
            return values[0]
        email="mail@example.test"
        password=secrets.token_urlsafe(20)
        user=call("auth/register",dict(name="Test",email=email,password=password,acceptTerms=True))
        call("rooms",status=403)
        call("auth/resend",{},csrf=user["csrf"])
        verify=token("verify")
        call("auth/verify",dict(token=verify))
        call("rooms")
        call("auth/verify",dict(token=verify),400)
        call("auth/forgot",dict(email=email))
        reset=token("reset")
        new=secrets.token_urlsafe(20)
        call("auth/reset",dict(token=reset,password=new))
        call("me",status=401)
        call("auth/login",dict(email=email,password=password),401)
        call("auth/login",dict(email=email,password=new))
        call("auth/reset",dict(token=reset,password=new),400)
        print("Local issuance, resend throttle, verification, reset, session revocation and replay checks passed")
    finally:
        proc.terminate()
        proc.wait(timeout=20)
