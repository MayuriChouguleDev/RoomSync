"""Integration test against a running RoomSync v2 server and disposable DB.
Set ADMIN_EMAIL/ADMIN_PASSWORD to the test bootstrap administrator."""
import json, urllib.request, urllib.error, http.cookiejar, uuid, os, pathlib, datetime
BASE=os.getenv("ROOMSYNC_TEST_URL","http://127.0.0.1:8080")+"/api"
class Client:
 def __init__(self):self.opener=urllib.request.build_opener(urllib.request.ProxyHandler({}),urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()));self.csrf=""
 def call(self,path,method="GET",body=None,expected=200,csrf=True,headers=None,raw=False):
  hdr={"Content-Type":"application/json",**(headers or {})}
  if self.csrf and csrf:hdr["X-CSRF-Token"]=self.csrf
  value=body if isinstance(body,bytes) else json.dumps(body).encode() if body is not None else None
  req=urllib.request.Request(BASE+path,data=value,headers=hdr,method=method)
  try:
   with self.opener.open(req,timeout=25) as r:status=r.status;data=r.read() if raw else json.load(r)
  except urllib.error.HTTPError as e:
   status=e.code
   try:data=json.loads(e.read())
   except Exception:data={}
  assert status==expected,(path,status,data)
  if isinstance(data,dict) and "csrf" in data:self.csrf=data["csrf"]
  return data
def register(c,name):
 address=name+uuid.uuid4().hex+"@example.test"
 p=c.call("/auth/register","POST",{"name":name,"email":address,"password":"Test-only-123456","acceptTerms":True})["profile"]
 assert not p["profileComplete"]
 c.call("/profile","PUT",{"name":name,"age":24,"occupation":"Engineer","city":"Bengaluru","area":"Koramangala","minBudget":15000,"maxBudget":20000,"bio":"Clean and respectful.","sleep":"Early bird","clean":"Daily tidy"})
 return p
def listing(title):return {"title":title,"area":"Koramangala","city":"Bengaluru","rent":15000,"deposit":30000,"available":(datetime.date.today()+datetime.timedelta(days=10)).isoformat(),"type":"Private room","description":"Integration test listing."}
def main():
 guest,admin,a,b=Client(),Client(),Client(),Client()
 assert guest.call("/health")["status"]=="ok";guest.call("/me",expected=401)
 conf=guest.call("/public/config");assert conf["demoEnabled"]
 p=guest.call("/auth/demo","POST",{})["profile"];assert p["guest"]
 matches=guest.call("/matches");assert len(matches)==6 and matches[0]["matchMethod"]=="python-content-knn",matches[:1]
 assert all("Isha" in x["name"] for x in guest.call("/matches?q=Isha"))
 guest.call("/admin/overview",expected=403);assert guest.call("/billing/status")["plan"]=="FREE"
 guest.call("/billing/demo","POST",{"plan":"PRO"});assert guest.call("/billing/status")["roomLimit"]==8
 guest.call("/billing/checkout","POST",{"plan":"PRO","acceptTerms":True},expected=400)
 pa=register(a,"Alice");pb=register(b,"Bob")
 ma=a.call("/matches");assert any(x["id"]==pb["id"] for x in ma) and all(not x["sample"] for x in ma)
 assert all(x["sample"] for x in guest.call("/matches"))
 a.call("/admin/overview",expected=403)
 a.call("/billing/demo","POST",{"plan":"PLUS"},expected=403)
 a.call("/billing/checkout","POST",{"plan":"PLUS","acceptTerms":True},expected=503)
 assert a.call("/favorites/"+str(pb["id"]),"POST",{})["saved"]
 a.call("/profile","PUT",{"bio":"forbidden"},expected=403,csrf=False)
 a.call("/profile","PUT",{"bio":"forbidden"},expected=403,headers={"Origin":"https://other-origin.example"})
 c=a.call("/connections/"+str(pb["id"]),"POST",{});assert c["status"]=="PENDING"
 a.call("/messages/"+str(c["id"]),"POST",{"body":"not yet"},expected=403)
 b.call("/connections/"+str(c["id"])+"/respond","POST",{"accept":True})
 a.call("/messages/"+str(c["id"]),"POST",{"body":"Hello Bob!"});assert b.call("/messages/"+str(c["id"]))[-1]["body"]=="Hello Bob!"
 a.call("/agreements","POST",{"title":"House draft","rules":"Quiet after 10 PM"})
 r=a.call("/rooms","POST",listing("Alice room")) ; rid=r["id"];assert r["reviewState"]=="PENDING"
 a.call("/rooms","POST",listing("Extra room"),expected=409)
 assert not any(x["id"]==rid for x in b.call("/rooms"))
 # Owner photo upload, not exposed until moderation.
 image=(pathlib.Path(__file__).resolve().parent.parent/"frontend/public/images/room1.jpg").read_bytes()
 boundary="room-sync-test-"+uuid.uuid4().hex
 upload=(f"--{boundary}\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"room.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").encode()+image+f"\r\n--{boundary}--\r\n".encode()
 a.call("/rooms/"+str(rid)+"/photo","POST",upload,headers={"Content-Type":"multipart/form-data; boundary="+boundary})
 assert a.call("/rooms/"+str(rid)+"/photo",raw=True).startswith(b"\xff\xd8")
 b.call("/rooms/"+str(rid)+"/photo",expected=404)
 ad=admin.call("/auth/login","POST",{"email":os.environ["ADMIN_EMAIL"],"password":os.environ["ADMIN_PASSWORD"]})["profile"];assert ad["role"]=="ADMIN"
 assert admin.call("/admin/overview")["pendingRooms"]>=1
 assert any(x["id"]==rid for x in admin.call("/admin/rooms"))
 admin.call("/admin/rooms/"+str(rid)+"/review","POST",{"state":"APPROVED","note":"Test review complete"})
 assert any(x["id"]==rid for x in b.call("/rooms"))
 assert b.call("/rooms/"+str(rid)+"/photo",raw=True).startswith(b"\xff\xd8")
 a.call("/report/"+str(pb["id"]),"POST",{"reason":"Test report"})
 report=next(x for x in admin.call("/admin/reports") if x["targetId"]==pb["id"])
 admin.call("/admin/reports/"+str(report["id"])+"/resolve","POST",{"state":"RESOLVED","note":"Reviewed for the integration test"})
 admin.call("/admin/users/"+str(pb["id"])+"/state","POST",{"state":"SUSPENDED","note":"Test suspension"})
 b.call("/me",expected=401)
 assert not any(x["id"]==pb["id"] for x in a.call("/matches"))
 assert len(admin.call("/admin/audit"))>=3
 guest.call("/billing/webhook","POST",{"event":"subscription.charged"},expected=403,csrf=False)
 a.call("/auth/deactivate","POST",{"password":"Test-only-123456","confirm":"DEACTIVATE"})
 a.call("/me",expected=401)
 print("PASS: Python KNN & search, demo isolation, account onboarding, mutual consent/chat, verified permissions, admin moderation and audit, room photo access, plan limits, test billing isolation, CSRF/origin, deactivation.")
if __name__=="__main__":main()
