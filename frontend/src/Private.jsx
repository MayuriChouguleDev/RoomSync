import React,{useEffect,useRef,useState} from "react";
import {Phone,Video,MapPin} from "lucide-react";
import {MapView} from "./Maps.jsx";

function Media({stream,local=false}){
  const ref=useRef(null),[blocked,setBlocked]=useState(false);
  function play(){
    ref.current?.play().then(()=>setBlocked(false)).catch(e=>{
      if(e.name==="NotAllowedError")setBlocked(true);
    });
  }
  useEffect(()=>{
    const video=ref.current;
    video.srcObject=stream;
    play();
    return ()=>{video.srcObject=null};
  },[stream]);
  return <><video autoPlay playsInline muted={local} ref={ref} className={local?"self-view":"remote-view"}/>
    {blocked&&<button onClick={play}>Play call media</button>}</>;
}
const mediaAvailable=()=>Boolean(window.RTCPeerConnection&&navigator.mediaDevices?.getUserMedia);
const stamp=()=>crypto.randomUUID();
export function usePrivate(me,csrf,api,connections,notify,enabled){
  const [ready,setReady]=useState(false),[call,setCall]=useState(null),[sharing,setSharing]=useState(null),
    [locations,setLocations]=useState({}),[minutes,setMinutes]=useState(15),[picker,setPicker]=useState(false),
    [now,setNow]=useState(Date.now()),[missed,setMissed]=useState([]);
  const [viewing,setViewing]=useState(null);
  const socket=useRef(),current=useRef(),active=useRef(),handler=useRef();
  const person=cid=>connections.find(x=>x.id===cid)?.person.name||"Connection";
  function send(session,type,fields={}){
    if(socket.current?.readyState!==1)return false;
    socket.current.send(JSON.stringify({cid:session.cid,id:session.id,type,...fields}));return true;
  }
  function display(c,fields){
    if(current.current===c){Object.assign(c,fields);setCall({...c})}
  }
  function end(signal=true){
    const c=current.current;if(!c)return;
    current.current=null;
    if(signal)send(c,"end");
    clearTimeout(c.timer);c.pc?.close();c.stream?.getTracks().forEach(t=>t.stop());
    setCall(null);
  }
  function stop(signal=true){
    const s=active.current;if(!s)return;
    active.current=null;
    if(s.watch!=null)navigator.geolocation.clearWatch(s.watch);
    clearTimeout(s.timer);if(signal)send(s,"stop");setSharing(null);
  }
  function fail(c,reason){
    if(current.current===c){end();notify(reason,"error")}
  }
  async function offer(c,restart=false){
    const pc=c.pc;
    await pc.setLocalDescription(await pc.createOffer({iceRestart:restart}));
    if(current.current===c)send(c,"offer",{value:pc.localDescription});
  }
  async function startMedia(c){
    if(!c||c.status==="Connecting")return;
    display(c,{status:"Connecting"});
    c.timer=setTimeout(()=>fail(c,"Media permission or connection timed out"),45000);
    try{
      const config=await api("/calls/"+c.cid+"/ice");
      if(current.current!==c)return;
      const stream=await navigator.mediaDevices.getUserMedia({audio:true,video:c.video?{facingMode:"user",width:{ideal:640},height:{ideal:480},frameRate:{ideal:20}}:false});
      if(current.current!==c){stream.getTracks().forEach(t=>t.stop());return}
      c.stream=stream;
      const pc=c.pc=new RTCPeerConnection(config);
      stream.getTracks().forEach(track=>pc.addTrack(track,stream));
      const remote=new MediaStream();
      pc.ontrack=e=>{
        remote.addTrack(e.track);
        display(c,{remote});
      };
      pc.onicecandidate=e=>{if(e.candidate&&current.current===c)send(c,"ice",{value:e.candidate})};
      pc.onconnectionstatechange=()=>{
        if(current.current!==c)return;
        if(pc.connectionState==="connected"){
          clearTimeout(c.timer);display(c,{status:"Connected",started:c.started||Date.now(),retries:0});
        }else if(["failed","disconnected"].includes(pc.connectionState)){
          if(c.retries>=2){fail(c,"Connection lost");return}
          display(c,{status:"Reconnecting",retries:(c.retries||0)+1});
          clearTimeout(c.timer);c.timer=setTimeout(()=>fail(c,"Reconnection timed out"),25000);
          if(c.outgoing)offer(c,true).catch(()=>fail(c,"Could not reconnect"));
        }
      };
      display(c,{stream});
      if(c.video)navigator.mediaDevices.enumerateDevices().then(devices=>display(c,{switchable:devices.filter(d=>d.kind==="videoinput").length>1})).catch(()=>{});
      clearTimeout(c.timer);c.timer=setTimeout(()=>fail(c,"Connection timed out"),35000);
      if(c.outgoing)await offer(c);else send(c,"accept");
    }catch(e){console.warn("RTC: media setup failed",e.name);fail(c,e.name==="NotAllowedError"?"Camera or microphone permission denied":e.message||"Media unavailable")}
  }
  async function flip(){
    const c=current.current,old=c.stream.getVideoTracks()[0];
    try{
      const facingMode=old.getSettings().facingMode==="environment"?"user":"environment";
      const replacement=await navigator.mediaDevices.getUserMedia({video:{facingMode:{exact:facingMode}}});
      const track=replacement.getVideoTracks()[0];
      if(current.current!==c){track.stop();return}
      track.enabled=old.enabled;
      try{await c.pc.getSenders().find(s=>s.track===old).replaceTrack(track)}catch(e){track.stop();throw e}
      old.stop();c.stream.removeTrack(old);c.stream.addTrack(track);display(c,{stream:c.stream});
    }catch{notify("Other camera unavailable","error")}
  }
  function ring(cid,video){
    if(!mediaAvailable()||!ready||current.current){notify("Calling unavailable","error");return}
    const c={id:stamp(),cid,outgoing:true,status:"Calling",video,queue:[]};
    current.current=c;setCall(c);
    if(!send(c,"ring",{video}))fail(c,"Offline");
  }
  function share(cid){
    if(!navigator.geolocation){notify("GPS unavailable","error");return}
    if(active.current||document.hidden)return;
    const s={cid,id:stamp(),minutes,until:Date.now()+(minutes||5)*60000};
    active.current=s;setSharing(s);setPicker(false);
    s.timer=setTimeout(()=>stop(),(minutes||5)*60000);
    if(!send(s,"share",{minutes}))stop(false);
  }
  function watch(s){
    const update=p=>{
      if(active.current!==s)return;
      if(document.hidden||Date.now()>=s.until){stop();return}
      if(!send(s,"position",{lat:p.coords.latitude,lng:p.coords.longitude}))stop(false);
    };
    const error=e=>{
      if(active.current!==s)return;
      if(s.minutes&&e.code===2){
        notify("GPS signal unavailable. Waiting for a new position.","error");
        return;
      }
      stop();notify("GPS unavailable or denied. Sharing stopped.","error");
    };
    const options={maximumAge:0,timeout:20000,enableHighAccuracy:true};
    if(s.minutes===0)navigator.geolocation.getCurrentPosition(update,error,options);
    else s.watch=navigator.geolocation.watchPosition(update,error,options);
  }
  async function refreshMissed(){
    if(enabled)try{setMissed(await api("/calls/missed"))}catch{}
  }
  handler.current=async m=>{
    const c=current.current,s=active.current;
    if(m.type==="ready"){setReady(true);refreshMissed();return}
    if(m.type==="error"){notify(m.reason,"error");if(c)end();if(s)stop();return}
    if(m.type==="ring"){
      if(c||!mediaAvailable()){send(m,"end");return}
      current.current={...m,status:"Incoming",queue:[]};setCall(current.current);return;
    }
    if(m.type==="sharing"&&s?.id===m.id){watch(s);return}
    if(m.type==="position"){
      if(m.until>Date.now())setLocations(old=>({...old,[m.cid]:m}));
      return;
    }
    if(m.type==="stopped"){
      if(s?.id===m.id)stop(false);
      setLocations(old=>old[m.cid]?.id===m.id?{...old,[m.cid]:null}:old);return;
    }
    if(!c||c.id!==m.id)return;
    if(m.type==="ended"){end(false);notify("Call "+m.reason);setTimeout(refreshMissed,600);return}
    try{
      if(m.type==="accept"&&c.outgoing){await startMedia(c);return}
      if(m.type==="ice"){
        if(c.pc?.remoteDescription)await c.pc.addIceCandidate(m.value);else c.queue.push(m.value);
      }
      if(m.type==="offer"||m.type==="answer"){
        await c.pc.setRemoteDescription(m.value);
        for(const item of c.queue.splice(0))await c.pc.addIceCandidate(item);
        if(m.type==="offer"){
          await c.pc.setLocalDescription(await c.pc.createAnswer());
          send(c,"answer",{value:c.pc.localDescription});
        }
      }
    }catch{fail(c,"Call negotiation failed")}
  };
  useEffect(()=>{
    if(!enabled)return;
    let live=true,retry;
    function connect(){
      const ws=socket.current=new WebSocket((location.protocol==="https:"?"wss://":"ws://")+location.host+"/api/private-events");
      ws.onopen=()=>ws.send(JSON.stringify({type:"hello",csrf}));
      ws.onmessage=e=>{if(live)handler.current(JSON.parse(e.data))};
      ws.onclose=e=>{
        if(!live)return;
        setReady(false);end(false);stop(false);setLocations({});
        if(![1000,1008].includes(e.code))retry=setTimeout(connect,4500);
      };
    }
    connect();
    function leaving(){stop();end()}
    function visibility(){if(document.hidden)stop()}
    window.addEventListener("pagehide",leaving);document.addEventListener("visibilitychange",visibility);
    return ()=>{live=false;clearTimeout(retry);leaving();socket.current?.close();setLocations({});setReady(false);setMissed([]);
      window.removeEventListener("pagehide",leaving);document.removeEventListener("visibilitychange",visibility)};
  },[enabled,me?.id,csrf]);
  useEffect(()=>{
    if(!enabled)return;
    const tick=setInterval(()=>{setNow(Date.now());setLocations(old=>{
      if(!Object.values(old).some(v=>v&&v.until<=Date.now()))return old;
      return Object.fromEntries(Object.entries(old).filter(([,v])=>v?.until>Date.now()));
    })},1000);
    return ()=>clearInterval(tick)
  },[enabled]);
  function toggle(kind){
    const c=current.current,track=c.stream.getTracks().find(t=>t.kind===kind);
    if(track){track.enabled=!track.enabled;display(c,{[kind+"Off"]:!track.enabled})}
  }
  function controls(cid){
    const loc=locations[cid];
    return <><div className="rtc-tools">
      <button disabled={!mediaAvailable()||!ready||!!call} onClick={()=>ring(cid,false)}><Phone size={16}/>Voice call</button>
      <button disabled={!mediaAvailable()||!ready||!!call} onClick={()=>ring(cid,true)}><Video size={16}/>Video call</button>
      <button disabled={!ready||!!sharing} onClick={()=>setPicker(picker===cid?null:cid)}><MapPin size={16}/>Share location</button>
    </div>
    {!mediaAvailable()&&<small role="status">This browser does not support calls. Try another browser over HTTPS.</small>}
    {!ready&&<small role="status">Calls and location sharing unavailable. Check your connection or reload this tab.</small>}
    {picker===cid&&<div className="share-panel"><p>Share your precise GPS position with {person(cid)} only. A snapshot expires after five minutes. Switching tabs stops sharing.</p>
      <select aria-label="Sharing duration" value={minutes} onChange={e=>setMinutes(Number(e.target.value))}>
        <option value="0">One snapshot</option>{[15,30,60].map(n=><option key={n} value={n}>{n} minutes live</option>)}</select>
      <button className="btn" disabled={!!sharing} onClick={()=>share(cid)}>Start sharing</button></div>}
    {loc&&loc.until>now&&<details className="location-card"><summary>{loc.once?"Shared position":"Live location"} · expires {new Date(loc.until).toLocaleTimeString()}</summary>
      <p>Opening map tiles and directions sends the selected area to the map provider.</p>
      {viewing===loc.id?<MapView point={[loc.lat,loc.lng]}/>:<button onClick={()=>setViewing(loc.id)}>Load shared map</button>}
      <a target="_blank" rel="noreferrer" href={"https://www.google.com/maps/dir/?api=1&destination="+loc.lat+","+loc.lng}>Directions</a></details>}
    </>;
  }
  const elapsed=call?.started?Math.max(0,Math.floor((now-call.started)/1000)):0;
  const overlay=<>
    {sharing&&<div role="status" className="sharing">Sharing with {person(sharing.cid)} until {new Date(sharing.until).toLocaleTimeString()} <button onClick={()=>stop()}>Stop sharing</button></div>}
    {call&&<section className="call-panel" role="dialog" aria-label="Private call">
      <h2>{person(call.cid)}</h2><p>{call.video?"Video call":"Voice call"} · <b>{call.status}</b> {call.started&&Math.floor(elapsed/60)+":"+String(elapsed%60).padStart(2,"0")}</p>
      <div className={call.video?"streams":"audio-stream"}>{call.remote&&<Media stream={call.remote}/>}{call.video&&call.stream&&<Media local stream={call.stream}/>}</div>
      <div className="rtc-tools">
        {call.status==="Incoming"&&<button onClick={()=>startMedia(current.current)}>Accept call</button>}
        {call.stream&&<button onClick={()=>toggle("audio")}>{call.audioOff?"Unmute":"Mute"}</button>}
        {call.stream&&call.video&&<button onClick={()=>toggle("video")}>{call.videoOff?"Camera on":"Camera off"}</button>}
        {call.switchable&&<button onClick={flip}>Switch camera</button>}
        <button className="hangup" onClick={()=>end()}>{call.status==="Incoming"?"Decline":call.status==="Calling"?"Cancel call":"End call"}</button>
      </div></section>}
  </>;
  return {controls,overlay,ring,ready,missed,refreshMissed,dismiss:async id=>{await api("/calls/missed/"+id,{method:"DELETE"});refreshMissed()}};
}
