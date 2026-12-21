"""Private internal matching API. Standard-library server; optional scikit-learn KNN."""
import os, json, hmac
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from model import rank, NearestNeighbors
class Handler(BaseHTTPRequestHandler):
    def reply(self, status, payload):
        data=json.dumps(payload,allow_nan=False).encode()
        self.send_response(status);self.send_header("Content-Type","application/json")
        self.send_header("Content-Length",str(len(data)));self.end_headers();self.wfile.write(data)
    def do_GET(self):
        if self.path=="/health":
            self.reply(200,{"status":"ok","model":"content-knn","engine":"scikit-learn" if NearestNeighbors else "python"})
        else:self.reply(404,{"error":"Not found"})
    def do_POST(self):
        if self.path!="/rank":self.reply(404,{"error":"Not found"});return
        secret=os.environ.get("ML_TOKEN","")
        if secret and not hmac.compare_digest(self.headers.get("X-ML-Token",""),secret):
            self.reply(403,{"error":"Forbidden"});return
        try:
            length=int(self.headers.get("Content-Length","0"))
            if not 0<length<=2_000_000:raise ValueError("Invalid payload")
            data=json.loads(self.rfile.read(length))
            candidates=data["candidates"]
            if not isinstance(candidates,list) or len(candidates)>500:raise ValueError("Too many candidates")
            self.reply(200,{"model":"content-knn","ranked":rank(candidates)})
        except (ValueError,TypeError,KeyError,OverflowError):
            self.reply(400,{"error":"Invalid ranking input"})
    def log_message(self, fmt,*args):
        # Do not log bodies or profile data.
        print("%s %s"%(self.command,self.path),flush=True)
if __name__=="__main__":
    ThreadingHTTPServer((os.environ.get("ML_BIND","127.0.0.1"),int(os.environ.get("ML_PORT","8091"))),Handler).serve_forever()
