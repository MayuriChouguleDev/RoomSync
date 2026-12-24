"""Run the bundled Java and Python services for local development. Python 3 + Java 21."""
import os, subprocess, sys, time, secrets, pathlib, signal
root=pathlib.Path(__file__).resolve().parent
env=os.environ.copy()
env.setdefault("ML_TOKEN",secrets.token_urlsafe(32))
env.setdefault("ML_BIND","127.0.0.1");env.setdefault("ML_PORT","8091")
env.setdefault("ML_URL","http://127.0.0.1:"+env["ML_PORT"])
if env.get("ROOMSYNC_ENV")=="demo":
    env["DEMO_ENABLED"]="true"
    env["DB_JDBC_URL"]="jdbc:h2:mem:demo;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE"
env.setdefault("BILLING_MODE","test")
env.setdefault("PUBLIC_URL","http://localhost:"+env.get("PORT","8080"))
jar=root/"target/roomsync-2.0.0-exec.jar"
if not jar.exists():sys.exit("Build frontend and run mvn package first. See IMPLEMENTATION_PLAN.md")
ml=subprocess.Popen([sys.executable,str(root/"ml-service/server.py")],cwd=root,env=env)
java=None
try:
    print("RoomSync: "+env["PUBLIC_URL"],flush=True)
    java=subprocess.Popen(["java","-Djava.awt.headless=true","-jar",str(jar)],cwd=root,env=env)
    while ml.poll() is None and java.poll() is None:time.sleep(.5)
except KeyboardInterrupt:pass
finally:
    for proc in (java,ml):
        if proc and proc.poll() is None:
            proc.terminate()
            try:proc.wait(timeout=5)
            except subprocess.TimeoutExpired:proc.kill()
