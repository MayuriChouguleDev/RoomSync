import React,{useEffect,useRef,useState} from "react";
import L from "leaflet";
import "leaflet/dist/leaflet.css";
import "leaflet.markercluster";
import "leaflet.markercluster/dist/MarkerCluster.css";
import "leaflet.markercluster/dist/MarkerCluster.Default.css";
import "./connect.css";

let config={};
export function configureMaps(settings){config=settings}
export function locate(accept,fail){
  if(!navigator.geolocation){fail("GPS unavailable. Enter a locality or choose a point on the map.");return}
  navigator.geolocation.getCurrentPosition(p=>accept([p.coords.latitude,p.coords.longitude]),
    ()=>fail("Location unavailable or denied. Enter a locality or select a point manually."),{timeout:12000,maximumAge:0});
}
function marker(text,kind=""){
  const label=document.createElement("span");label.textContent=text;
  return L.divIcon({html:label,className:"rent-pin "+kind,iconSize:[80,30],iconAnchor:[40,15]});
}
export function MapView({rooms=[],point,onSelect,onOpen,radius=0,draggable=false}){
  const el=useRef(null),[failed,setFailed]=useState(false);
  const callbacks=useRef({});callbacks.current={onSelect,onOpen};
  const items=rooms.filter(r=>r.mapLat!=null&&r.mapLng!=null);
  const key=JSON.stringify([items.map(r=>[r.id,r.mapLat,r.mapLng,r.rent]),point,radius]);
  useEffect(()=>{
    const map=L.map(el.current,{scrollWheelZoom:false,zoomAnimation:false,fadeAnimation:false,markerZoomAnimation:false}).setView(point||[21,78],point?14:4);
    const useKey=!!config.mapKey;
    if(useKey||!config.production){
      const template=useKey?"https://api.maptiler.com/maps/streets-v2/256/{z}/{x}/{y}.png?key="+encodeURIComponent(config.mapKey):"https://tile.openstreetmap.org/{z}/{x}/{y}.png";
      L.tileLayer(template,{maxZoom:19,attribution:(useKey?'<a href="https://www.maptiler.com/copyright/">MapTiler</a> | ':"")+'© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'})
        .on("tileerror",()=>setFailed(true)).addTo(map);
    }else setFailed(true);
    const group=L.markerClusterGroup({animate:false,maxClusterRadius:48,maxZoom:19});
    map.setMaxZoom(19);
    const bounds=[];
    for(const r of items){
      const pos=[r.mapLat,r.mapLng];bounds.push(pos);
      group.addLayer(L.marker(pos,{icon:marker("₹"+Number(r.rent).toLocaleString("en-IN")),title:"Show "+r.title})
        .on("click",()=>callbacks.current.onOpen?.(r)));
    }
    group.addTo(map);
    function pick(p){callbacks.current.onSelect?.([Number(p.lat.toFixed(2)),Number(p.lng.toFixed(2))])}
    if(onSelect)map.on("click",e=>pick(e.latlng));
    if(point){
      const pin=L.marker(point,{draggable,icon:marker(draggable?"Move pin":"Here","here-pin")}).addTo(map);
      if(draggable)pin.on("dragend",()=>pick(pin.getLatLng()));
      if(radius)map.fitBounds(L.circle(point,{radius:radius*1000,weight:1,fillOpacity:.06}).addTo(map).getBounds());
    }else if(bounds.length)map.fitBounds(bounds,{maxZoom:14,padding:[42,42]});
    const resize=new ResizeObserver(()=>map.invalidateSize());resize.observe(el.current);
    return ()=>{resize.disconnect();map.stop();map.remove()};
  },[key]);
  return <div><div className="room-map" ref={el} aria-label="Interactive location map"/>
    {failed&&<small role="status">Street tiles unavailable. Use the list or coordinate fields.</small>}</div>
}
export function Picker({room}){
  const [point,setPoint]=useState(room.mapLat==null?null:[room.mapLat,room.mapLng]),[error,setError]=useState("");
  const [open,setOpen]=useState(!!point);
  function choose(p){setPoint(p.map(x=>Number(x.toFixed(2))));setError("")}
  return <fieldset><legend>Approximate location</legend>
    <p>Choose your neighbourhood. The saved pin is rounded to roughly a kilometre. Leave your exact address out of the listing.</p>
    {!open?<button type="button" className="btn outline" onClick={()=>setOpen(true)}>Choose on map</button>:<>
      <MapView point={point} onSelect={choose} draggable/>
      <div className="form-grid">{["Latitude","Longitude"].map((label,i)=><label key={label} className="field">{label}
      <input type="number" step="any" max={i?180:90} min={i?-180:-90} defaultValue={point?.[i]??""} key={point?.[i]} onBlur={e=>{
        const inputs=e.target.closest(".form-grid").querySelectorAll("input");
        if([...inputs].every(x=>x.value&&x.validity.valid))choose([...inputs].map(x=>Number(x.value)));
      }}/></label>)}</div>
      <button type="button" className="btn outline" onClick={()=>locate(choose,setError)}>Use my current area</button>
      <button type="button" className="link-btn" onClick={()=>{setPoint(null);setOpen(false)}}>Remove pin</button>
      {error&&<p role="alert">{error}</p>}
    </>}
    <input type="hidden" name="mapLat" value={point?.[0]??""}/><input type="hidden" name="mapLng" value={point?.[1]??""}/>
  </fieldset>
}
function LocalitySearch({choose}){
  const [text,setText]=useState(""),[results,setResults]=useState([]),[status,setStatus]=useState("");
  const pending=useRef(null);
  useEffect(()=>()=>pending.current?.abort(),[]);
  if(!config.mapKey)return null;
  async function lookup(){
    pending.current?.abort();
    const request=pending.current=new AbortController();
    setResults([]);setStatus("Searching…");
    try{
      const url="https://api.maptiler.com/geocoding/"+encodeURIComponent(text.trim())+".json?"+
        new URLSearchParams({key:config.mapKey,limit:"5",types:"locality,municipality"});
      const res=await fetch(url,{signal:request.signal,credentials:"omit"});
      if(!res.ok)throw new Error();
      const matches=(await res.json()).features
        .map(f=>({...f,center:f.center??f.geometry?.coordinates}))
        .filter(f=>Array.isArray(f.center)&&f.center.length===2&&f.center.every(Number.isFinite)
          &&Math.abs(f.center[0])<=180&&Math.abs(f.center[1])<=90);
      setResults(matches);setStatus(matches.length?"Choose a search centre":"No matching areas");
    }catch(err){if(!request.signal.aborted)setStatus("Area lookup unavailable. Select a point manually.")}
  }
  return <section>
    <label className="field">Town or neighbourhood
      <input maxLength={100} value={text} onChange={e=>{pending.current?.abort();setText(e.target.value);setResults([]);setStatus("")}}/>
    </label>
    <small>Search sends this area to MapTiler. Omit street addresses.</small>
    <button className="btn outline" type="button" disabled={text.trim().length<2} onClick={lookup}>Search map</button>
    <p role="status">{status}</p>
    {results.map(f=><button type="button" className="link-btn" key={f.id} onClick={()=>{
      choose([f.center[1],f.center[0]]);setResults([]);setStatus("");setText(f.place_name||f.text)
    }}>{f.place_name||f.text}</button>)}
  </section>
}
export function DiscoveryMap({rooms,point,setPoint,radius,setRadius,onOpen}){
  const [error,setError]=useState("");
  function choose(pos){setPoint(pos.map(v=>Number(v.toFixed(3))));setError("")}
  return <div className="nearby"><LocalitySearch choose={choose}/><div className="map-controls">
    <button className="btn" onClick={()=>locate(choose,setError)}>Use GPS nearby</button>
    {[1,5,10].map(n=><button key={n} aria-pressed={radius===n} onClick={()=>setRadius(n)}>{n} km</button>)}
    {point&&<button onClick={()=>setPoint(null)} className="link-btn">Clear location</button>}
  </div>
  <p>{error||"Search by area above, or tap the map to set a centre. Distances are approximate."}</p>
  <MapView point={point} onSelect={choose} radius={radius} rooms={rooms} onOpen={onOpen}/>
  <small>{rooms.filter(r=>r.mapLat!=null).length} mapped listings. Homes without a pin are available in the list without a radius.</small>
  </div>
}
