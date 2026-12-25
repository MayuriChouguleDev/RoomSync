"""Run from root with Python Playwright and the packaged jar. Disposable H2 only."""
import os, secrets, subprocess, time, urllib.request
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

import socket
with socket.socket() as sock:
    sock.bind(("127.0.0.1",0))
    port=str(sock.getsockname()[1])
url="http://127.0.0.1:"+port
java=str(Path(os.environ["JAVA_HOME"])/"bin"/"java") if os.getenv("JAVA_HOME") else "java"
password=secrets.token_urlsafe(20)
admin="reviewer@example.test"
env=dict(os.environ, DB_JDBC_URL="jdbc:h2:mem:browser;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
    DB_USERNAME="sa",DB_PASSWORD="",ROOMSYNC_ENV="development",DEMO_ENABLED="false",
    ADMIN_EMAIL=admin,ADMIN_PASSWORD=password,BILLING_MODE="disabled",ML_URL="http://127.0.0.1:1",
    PUBLIC_URL=url,PORT=port,BIND_ADDRESS="127.0.0.1",COOKIE_SECURE="false",
    PHOTO_S3_BUCKET="",PHOTO_VOLUME="",DEV_MAILBOX="false",REQUIRE_EMAIL_VERIFICATION="false",RESEND_API_KEY="",MAIL_FROM="")
webkit=os.getenv("ROOMSYNC_WEBKIT")=="1"
errors=[]
frames=[]
def button(page,label):
    page.get_by_role("button",name=label,exact=True).first.click()
def go(page,label):
    if page.get_by_label("Open menu").is_visible():
        page.get_by_label("Open menu").click()
    button(page,label)
def check_accessibility(page):
    page.wait_for_timeout(650) # let modal and route transitions finish
    script=Path("frontend/node_modules/axe-core/axe.min.js").read_text("utf8")
    result=page.evaluate("async () => {"+script+"\nreturn (await axe.run(document,{runOnly:['wcag2a','wcag2aa','wcag21a','wcag21aa']})).violations.map(x=>[x.id,x.nodes.length,x.nodes.map(n=>n.target[0])]);}")
    assert not result,result
    print("No axe violations in sampled view",flush=True)

def account(browser,name,width):
    mobile=width<600
    page=browser.new_page(viewport={"width":width,"height":900},is_mobile=mobile,has_touch=mobile)
    page.on("websocket",lambda ws:ws.on("framereceived",lambda frame:frames.append(frame)) if ws.url.endswith("/inbox-events") else None)
    page.route("https://tile.openstreetmap.org/**",lambda route:route.abort())
    import json
    page.on("websocket",lambda ws:ws.on("framereceived",lambda raw:print(json.loads(raw).get("type"),json.loads(raw).get("reason",""),flush=True)) if "private-events" in ws.url else None)
    page.context.grant_permissions(["geolocation"] if webkit else ["geolocation","camera","microphone"])
    page.context.set_geolocation({"latitude":18.5511,"longitude":73.7711})
    page.on("console",lambda msg:print(msg.text[:120],flush=True) if msg.text.startswith("RTC:") else None)
    page.on("pageerror",lambda error:errors.append(error.stack or str(error)))
    page.set_default_timeout(12000)
    page.add_init_script("""{
        const RealSocket=window.WebSocket;
        window.WebSocket=class extends RealSocket {
            constructor(...args){super(...args);if(this.url.endsWith("/private-events"))window.qaSocket=this}
        };
        const NativePeer = window.RTCPeerConnection;
        if(NativePeer) window.RTCPeerConnection = class extends NativePeer {
            constructor(...args){super(...args); window.lastPeer=this}
        }
    }""")
    page.goto(url)
    if name!="reviewer":
        button(page,"New here? Create an account")
        page.locator('[name=name]').fill(name)
        page.locator('[name=acceptTerms]').check()
    print("View 0",flush=True);check_accessibility(page)
    page.locator('[name=email]').fill(name+"@example.test")
    page.locator('[name=password]').fill(password)
    page.locator("form button").first.click()
    if name!="reviewer":
        page.locator(".intent").get_by_role("checkbox").nth(1 if name=="Tenant" else 0).check()
        page.get_by_label("I reviewed my lifestyle answers",exact=False).check()
        page.get_by_role("combobox",name="Work location").select_option("Home")
        print("View 1",flush=True);check_accessibility(page)
        button(page,"Save profile")
        page.get_by_text("Profile saved. Matches refreshed.").wait_for()
    return page

def exercise(browser,mobile):
    a=account(browser,"Tenant",1440)
    b=account(mobile,"Seeker",390)
    reviewer=account(browser,"reviewer",1280)
    go(a,"Find a room")
    button(a,"Post vacancy")
    form=a.locator(".vacancy")
    for field,value in dict(title="Balcony room",area="Baner",city="Pune",rent="14500",maintenance="500",
            available="2027-05-01",description="Morning sunlight <img src=x onerror=window.untrustedMarkup=true>",houseRules="Quiet after ten").items():
        form.locator("[name="+field+"]").fill(value)
    for i in range(10):
        form.locator(".facility-grid select").nth(i).select_option("included")
    form.locator("[name=furnishing]").select_option("Fully furnished")
    form.locator("[name=deposit]").fill("25000")
    button(a,"Choose on map")
    button(a,"Use my current area")
    expect(form.locator("[name=mapLat]")).to_have_value("18.55")
    form.locator("[name=sleep]").select_option("Early bird")
    form.locator("input[type=file]").set_input_files(["frontend/public/images/room1.jpg","frontend/public/images/room2.jpg"])
    expect(form.locator(".preview-grid img")).to_have_count(2)
    print("View 2",flush=True);check_accessibility(a)
    button(a,"Submit vacancy")
    a.get_by_text("Awaiting review",exact=False).first.wait_for()
    reviewer.reload()
    reviewer.get_by_text("Listing review",exact=True).first.click()
    print("View 3",flush=True);check_accessibility(reviewer)
    button(reviewer,"Approve")
    reviewer.locator("textarea").fill("Approved test")
    reviewer.locator("form button").last.click()
    reviewer.get_by_text("approved",exact=True).first.wait_for()
    go(b,"Find a room")
    b.get_by_placeholder("Search rooms or areas").fill("Baner")
    b.locator(".vac-filters select").first.select_option(label="Wi-Fi")
    button(b,"Explore map")
    if webkit:
        check_accessibility(b)
        button(b,"Use GPS nearby")
    else:
        b.context.clear_permissions()
        b.context.grant_permissions(["camera","microphone"])
        print("View 4",flush=True);check_accessibility(b)
        button(b,"Use GPS nearby")
        b.get_by_text("Location unavailable or denied",exact=False).wait_for()
        b.context.grant_permissions(["geolocation","camera","microphone"])
        print("View 4",flush=True);check_accessibility(b)
        button(b,"Use GPS nearby")
    button(b,"1 km")
    b.get_by_text("About 0.2 km away",exact=False).wait_for()
    b.locator(".rent-pin:not(.here-pin)").first.click()
    expect(b.locator(".thumbs img")).to_have_count(2)
    b.get_by_text("How this home fits").wait_for()
    included=b.locator("p").filter(has_text="Included").filter(has_text="Wardrobe")
    for item in ["Washing machine","Water purifier","Refrigerator","Wi-Fi","Geyser","Parking","Kitchen appliances","Furniture","Bed","Wardrobe"]:
        expect(included).to_contain_text(item)
    assert b.evaluate("document.documentElement.scrollWidth <= innerWidth")
    b.get_by_text("Morning sunlight <img",exact=False).wait_for()
    assert not b.evaluate("Boolean(window.untrustedMarkup)")
    response=b.request.get(url+"/api/rooms",params={"q":"' OR 1=1 --"})
    assert response.ok and response.json()==[]
    check_accessibility(b)
    button(b,"Contact flatmate")
    go(a,"Messages")
    a.get_by_text("Seeker",exact=True).first.click()
    button(a,"Review compatibility")
    a.get_by_text("Compatibility details").wait_for()
    print("View 5",flush=True);check_accessibility(a)
    button(a,"Back to enquiry")
    button(a,"Accept")
    for sender,recipient,text in [(a,b,"Hello seeker"),(b,a,"Hello tenant")]:
        sender.get_by_label("Message",exact=True).fill(text)
        button(sender,"Send message")
        recipient.locator(".chat-messages .theirs").filter(has_text=text).wait_for(timeout=12000)
    check_accessibility(a)
    if not webkit and os.getenv("ROOMSYNC_INTERRUPT")=="1":
        b.context.clear_permissions()
        b.context.grant_permissions(["geolocation"])
        button(a,"Video call")
        button(b,"Accept call")
        b.get_by_text("Camera or microphone permission denied",exact=False).first.wait_for()
        a.locator(".call-panel").wait_for(state="hidden")
        print("Media permission denied cleanly",flush=True)
        b.context.grant_permissions(["geolocation","camera","microphone"])
        button(b,"Share location")
        button(b,"Start sharing")
        a.locator(".location-card").wait_for()
        b.evaluate("window.qaSocket.close(4001)")
        a.locator(".location-card").wait_for(state="hidden")
        b.get_by_role("button",name="Stop sharing").wait_for(state="hidden")
        expect(b.get_by_role("button",name="Voice call")).to_be_enabled(timeout=16000)
        assert a.locator(".location-card").count()==0
        button(b,"Voice call")
        button(a,"Accept call")
        for page in (a,b):
            page.locator(".call-panel").get_by_text("Connected",exact=True).wait_for(timeout=45000)
            page.wait_for_function("() => document.querySelector('.remote-view')?.srcObject?.getAudioTracks().some(t=>t.readyState==='live'&&!t.muted)")
        button(b,"End call")
        assert not errors,errors
        print("Socket interruption revoked sharing, reconnected, then voice passed",flush=True)
        return
    if not webkit:
        print("Checking RTC and sharing",flush=True)
        for mode in ["Voice call","Video call"]:
            button(a,mode)
            button(b,"Accept call")
            for page in [a,b]:
                page.locator(".call-panel").get_by_text("Connected",exact=True).wait_for(timeout=60000)
                page.wait_for_function("() => document.querySelector('.remote-view')?.srcObject?.getAudioTracks().some(t=>t.readyState==='live'&&!t.muted)")
                if mode=="Video call":
                    page.wait_for_function("() => document.querySelector('.remote-view')?.videoWidth>0",timeout=35000,polling=200)
            print("View 6",flush=True);check_accessibility(b)
            button(b,"Mute")
            button(b,"Unmute")
            if mode=="Video call":
                button(a,"Camera off")
                button(a,"Camera on")
            button(b,"End call")
            a.locator(".call-panel").wait_for(state="hidden")
            print(mode,"connected",flush=True)
            if mode=="Voice call":a.wait_for_timeout(10500)
        button(b,"Share location")
        button(b,"Start sharing")
        a.locator(".location-card").wait_for()
        a.locator(".location-card summary").click()
        button(a,"Load shared map")
        a.locator(".location-card .here-pin").wait_for()
        b.context.set_geolocation({"latitude":18.56,"longitude":73.78})
        a.locator(".location-card a[href*='18.56']").wait_for()
        print("View 7",flush=True);check_accessibility(b)
        button(b,"Stop sharing")
        a.locator(".location-card").wait_for(state="hidden")
        button(b,"Share location")
        b.get_by_label("Sharing duration").select_option("0")
        button(b,"Start sharing")
        a.get_by_text("Shared position",exact=False).wait_for()
        print("View 7",flush=True);check_accessibility(b)
        button(b,"Stop sharing")
        a.locator(".location-card").wait_for(state="hidden")
        print("Location updates and manual stop passed",flush=True)
    go(b,"Find a room")
    b.get_by_role("button",name="View Balcony room").first.click()
    from datetime import datetime,timedelta
    b.locator(".visit-request input").fill((datetime.now()+timedelta(days=2)).strftime("%Y-%m-%dT%H:%M"))
    button(b,"Request visit")
    b.locator(".visits article").wait_for()
    go(a,"Visits")
    button(a,"Accept visit")
    a.locator(".visits input[name=address]").fill("Test meeting point")
    print("View 8",flush=True);check_accessibility(a)
    button(a,"Approve address sharing")
    b.get_by_text("Directions in Google Maps").wait_for(timeout=28000)
    button(a,"Revoke address")
    b.get_by_text("Directions in Google Maps").wait_for(state="hidden",timeout=28000)
    go(b,"Messages")
    go(a,"Messages")
    for sender,recipient,text in [(b,a,"I confirm the room"),(a,b,"Accommodation confirmed")]:
        sender.get_by_label("Message",exact=True).fill(text)
        button(sender,"Send message")
        recipient.locator(".chat-messages .theirs").filter(has_text=text).wait_for()
    print("Mutual accommodation confirmation passed",flush=True)
    go(a,"Find a room")
    button(a,"Manage")
    button(a,"Mark filled")
    a.get_by_text("FILLED",exact=False).first.wait_for()
    go(b,"Find a room")
    b.get_by_text("No rooms found").wait_for()
    assert "refresh" in frames and set(frames)=={"refresh"},frames
    go(a,"Groups")
    a.get_by_label("Group name").fill("Nest")
    a.get_by_label("Home preferences").fill("Two bedrooms")
    print("View 9",flush=True);check_accessibility(a)
    button(a,"Create group")
    button(a,"Invite Seeker")
    button_wait=a.get_by_role("button",name="Cancel invitation for Seeker")
    button_wait.wait_for()
    go(b,"Groups")
    button(b,"Join group")
    button(b,"Group chat")
    b.get_by_label("Group message").fill("Visit on Sunday?")
    button(b,"Send")
    button(a,"Refresh")
    a.get_by_text("100% across 1 scored pairs").wait_for()
    button(a,"Group chat")
    a.locator(".group-log").get_by_text("Visit on Sunday?",exact=False).wait_for()
    assert b.evaluate("document.documentElement.scrollWidth <= innerWidth")
    button(a,"Remove")
    a.get_by_role("button",name="Invite Seeker").wait_for()
    go(a,"Profile & settings")
    print("View 10",flush=True);check_accessibility(a)
    button(a,"Delete account permanently")
    a.locator("form.modal-form [name=password]").fill(password)
    a.locator("form.modal-form [name=confirm]").fill("DELETE MY ACCOUNT")
    print("View 11",flush=True);check_accessibility(a)
    with a.expect_response("**/api/auth/delete") as deletion:
        button(a,"Permanently delete my data")
    assert deletion.value.status==200
    a.get_by_role("button",name="New here? Create an account").wait_for()
    assert a.request.get(url+"/api/me").status==401
    assert b.request.get(url+"/api/me").status==200
    assert b.request.get(url+"/api/connections").json()==[]
    print("Account deletion and survivor isolation passed",flush=True)
    for _ in range(32):
        response=b.request.post(url+"/api/auth/demo",headers={"Origin":url},data={})
        if response.status==429:break
        assert response.status==404
    assert response.status==429
    assert not errors,errors
    print("Tenant, reviewer and mobile seeker passed")

with open("target/browser-server.log","w") as log:
    app=subprocess.Popen([java,"-jar","target/roomsync-2.0.0-exec.jar"],env=env,stdout=log,stderr=log)
    try:
        for _ in range(90):
            if app.poll() is not None:raise RuntimeError("See target/browser-server.log")
            try:
                urllib.request.urlopen(url+"/api/health",timeout=1).close()
                break
            except OSError:time.sleep(.5)
        else:raise RuntimeError("startup timeout")
        with sync_playwright() as p:
            # A deterministic moving luminance pattern avoids platform virtual camera differences.
            camera=Path("target/browser-input.y4m").resolve()
            with camera.open("wb") as stream:
                stream.write(b"YUV4MPEG2 W320 H240 F20:1 Ip A1:1 C420jpeg\n")
                for i in range(40):
                    row=bytes(32+(x+i*8)%192 for x in range(320))
                    stream.write(b"FRAME\n"+row*240+bytes([128])*(320*120))
            def launch():return p.chromium.launch(channel="chrome",headless=True,args=["--use-file-for-fake-video-capture="+str(camera),"--disable-accelerated-video-encode","--disable-accelerated-video-decode","--disable-background-timer-throttling","--use-fake-device-for-media-stream","--autoplay-policy=no-user-gesture-required"])
            browser,mobile=launch(),(p.webkit.launch(headless=True) if webkit else launch())
            try: exercise(browser,mobile)
            except Exception:
                for ctx in browser.contexts+mobile.contexts:
                    page=ctx.pages[0]
                    print(page.locator("body").inner_text()[-550:])
                    print(page.evaluate("""async () => {
                        if(!window.lastPeer) return [];
                        const stats=await lastPeer.getStats();
                        return [...stats.values()].filter(x=>x.kind==="video"&&["media-source","inbound-rtp","outbound-rtp"].includes(x.type))
                        .map(x=>[x.type,x.frames,x.framesEncoded,x.framesDecoded,x.packetsSent,x.packetsReceived,stats.get(x.codecId)?.mimeType])
                    }"""))
                raise
            finally:browser.close();mobile.close()
    finally:
        app.terminate()
        app.wait(timeout=15)
