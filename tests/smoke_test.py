"""Run against a running RoomSync server. Uses Python stdlib only."""
import json, urllib.request, urllib.error, http.cookiejar, uuid, os
BASE=os.getenv('ROOMSYNC_TEST_URL','http://127.0.0.1:8080')+'/api'
class Client:
    def __init__(self):
        self.opener=urllib.request.build_opener(urllib.request.ProxyHandler({}),urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
        self.csrf=''
    def call(self,p,method='GET',body=None,expected=200,with_csrf=True):
        headers={'Content-Type':'application/json'}
        if self.csrf and with_csrf:headers['X-CSRF-Token']=self.csrf
        req=urllib.request.Request(BASE+p,data=json.dumps(body).encode() if body is not None else None,headers=headers,method=method)
        try:
            with self.opener.open(req,timeout=10) as r: status=r.status; data=json.load(r)
        except urllib.error.HTTPError as e:
            status=e.code;data=json.loads(e.read())
        assert status==expected,(p,status,data)
        if isinstance(data,dict) and 'csrf' in data:self.csrf=data['csrf']
        return data
def main():
    c=Client();c.call('/me',expected=401)
    profile=c.call('/auth/demo','POST',{})['profile'];assert profile['guest']
    matches=c.call('/matches');assert len(matches)==6 and matches[0]['match']['eligible']
    p=matches[0];assert c.call('/favorites/'+str(p['id']),'POST',{})['saved']
    c.call('/profile','PUT',{'bio':'Smoke test demo','sleep':'Night owl'})
    room=c.call('/rooms','POST',{'title':'Test room','area':'Koramangala','city':'Bengaluru','rent':15000,'deposit':35000,'available':profile['moveIn'],'type':'Private room','description':'Test room.'})
    c.call('/rooms/'+str(room['id']),'DELETE')
    a=c.call('/agreements','POST',{'title':'Rules','rules':'Quiet hours.'})
    c.call('/agreements/'+str(a['id']),'PUT',{'title':'Updated','rules':'Quiet after 10.'})
    c.call('/agreements/'+str(a['id']),'DELETE')
    c.call('/profile','PUT',{'bio':'bad'},expected=403,with_csrf=False)
    conn=c.call('/connections/'+str(p['id']),'POST',{});assert conn['status']=='ACCEPTED'
    msg=c.call('/messages/'+str(conn['id']),'POST',{'body':'Hello from smoke test'});assert msg['body']=='Hello from smoke test'
    assert any(m['id']==msg['id'] for m in c.call('/messages/'+str(conn['id'])))
    a,b=Client(),Client()
    suffix=uuid.uuid4().hex
    def register(client,name):return client.call('/auth/register','POST',{'name':name,'email':name+suffix+'@example.test','password':'Test!Password123'})['profile']
    pa=register(a,'Alice');pb=register(b,'Bob')
    assert not any(x['sample'] for x in a.call('/matches'))
    assert all(x['sample'] for x in c.call('/matches'))
    ca=a.call('/connections/'+str(pb['id']),'POST',{});assert ca['status']=='PENDING'
    a.call('/messages/'+str(ca['id']),'POST',{'body':'Premature'},expected=403)
    b.call('/connections/'+str(ca['id'])+'/respond','POST',{'accept':True})
    a.call('/messages/'+str(ca['id']),'POST',{'body':'Hello Bob'})
    assert b.call('/messages/'+str(ca['id']))[-1]['body']=='Hello Bob'
    c.call('/messages/'+str(ca['id']),expected=404)
    b.call('/block/'+str(pa['id']),'POST',{})
    a.call('/messages/'+str(ca['id']),expected=403)
    a.call('/auth/logout','POST',{});a.call('/me',expected=401)
    print('PASS: session auth, demo isolation, matching, favorites, profile, rooms, agreement CRUD, CSRF, connection consent, chat authorization, blocking, logout.')
if __name__=='__main__':main()
