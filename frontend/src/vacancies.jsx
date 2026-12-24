import {Picker} from "./Maps.jsx";
import React, {useEffect, useState} from "react";
import {ArrowLeft, ArrowRight, Camera, X, Check, Home} from "lucide-react";
import "./vacancies.css";

export const facilities=["Washing machine","Water purifier","Refrigerator","Furniture","Wi-Fi","Geyser","Parking","Kitchen appliances","Bed","Wardrobe","Air conditioning","Balcony","Lift","Power backup","Security","Study table","Housekeeping"];
export const intentions={"Find a room":"I need a room","Have a spare room":"I have a room and need a flatmate","Find a flatmate":"I want to find flatmates and rent together"};
export const source=r=>({OWNER:"Property owner",TENANT:"Existing tenant"}[r.listedBy]||"Listing type unspecified");
const furnishing=["Fully furnished","Semi-furnished","Unfurnished","Unspecified"];
const fields={sleep:"Sleep schedule",clean:"Cleaning",smoke:"Smoking",pet:"Pets"};
const split=value=>value?value.split(","):[];
const rupees=value=>"₹"+Number(value).toLocaleString("en-IN");

export function Intentions({draft,change}){
  const selected=Array.isArray(draft.intentions)?draft.intentions:split(draft.intentions||draft.looking);
  return <fieldset className="intent wide"><legend>What do you need? Select all that apply.</legend>
    {Object.entries(intentions).map(([key,label])=><label key={key}>
      <input type="checkbox" checked={selected.includes(key)} onChange={e=>change("intentions",e.target.checked?[...selected,key]:selected.filter(x=>x!==key))}/>{label}
    </label>)}
  </fieldset>
}

export function Gallery({room}){
  const [selected,setSelected]=useState(0);
  const url=i=>room.photoCount?room.image+"?position="+i:room.image;
  return <div className="gallery">
    <img className="detail-room-image" src={url(selected)} alt={room.photoCount?"Property photo "+(selected+1):"Illustrative interior"}/>
    {room.photoCount>1&&<div className="thumbs">{Array.from({length:room.photoCount},(_,i)=>
      <button key={i} type="button" aria-pressed={selected===i} onClick={()=>setSelected(i)}><img src={url(i)} alt={"View photo "+(i+1)}/></button>)}</div>}
  </div>
}

export function RoomFacts({room:r}){
  const fit=r.compatibility;
  return <div className="facts">
    <h3>{source(r)} · {r.furnishing}</h3>
    <p>{rupees(r.rent+r.maintenance)} per month including {rupees(r.maintenance)} maintenance</p>
    {r.occupants!=null&&<p>{r.occupants} current occupants · {r.vacancies} open places when listed</p>}
    {r.facilities&&<p><b>Included</b> · {split(r.facilities).join(", ")}</p>}
    {r.paidFacilities&&<p><b>Extra charge</b> · {split(r.paidFacilities).join(", ")}</p>}
    {r.houseRules&&<p><b>House rules</b> · {r.houseRules}</p>}
    {Object.keys(fields).some(k=>r[k])&&<p><b>Preferences</b> · {Object.keys(fields).map(k=>r[k]).filter(Boolean).join(" · ")}</p>}
    {fit&&<section className="fit"><h3>How this home fits</h3>
      <p>{fit.withinBudget?"Within":"Above"} your monthly budget including maintenance</p>
      {fit.matches.length>0&&<p><Check size={16}/> Shared preferences · {fit.matches.join(", ")}</p>}
      {fit.discuss.length>0&&<p>Discuss with the household · {fit.discuss.join(", ")}</p>}
      {!fit.matches.length&&!fit.discuss.length&&<p>No specific lifestyle preferences to compare.</p>}
    </section>}
  </div>
}

export function VacancyForm({room={},options,api,done}){
  const [files,setFiles]=useState([]),[urls,setUrls]=useState([]),[busy,setBusy]=useState(""),[error,setError]=useState("");
  const [remove,setRemove]=useState(false);
  const [savedId,setSavedId]=useState(room.id);
  useEffect(()=>{
    const previews=files.map(file=>URL.createObjectURL(file));setUrls(previews);
    return ()=>previews.forEach(url=>URL.revokeObjectURL(url));
  },[files]);
  function choose(e){
    const added=[...e.target.files];e.target.value="";
    if(added.length+files.length>8||added.some(file=>!["image/png","image/jpeg"].includes(file.type)||file.size>2000000||!file.size)){
      setError("Choose up to eight JPEG or PNG files, each under 2 MB.");return;
    }
    setError("");setFiles([...files,...added]);setRemove(false);
  }
  function move(i,step){
    const copy=[...files];[copy[i],copy[i+step]]=[copy[i+step],copy[i]];setFiles(copy);
  }
  async function submit(e){
    e.preventDefault();
    const form=new FormData(e.currentTarget);
    const data=Object.fromEntries(form);
    if(data.mapLat===""){data.mapLat=null;data.mapLng=null}
    data.facilities=form.getAll("included");data.paidFacilities=form.getAll("paid");
    delete data.included;delete data.paid;
    setError("");setBusy("Saving listing…");
    let stored=false;
    try{
      const result=await api("/rooms"+(savedId?"/"+savedId:""),{method:savedId?"PUT":"POST",body:data});
      stored=true;setSavedId(result.id);
      if(files.length){
        const body=new FormData();files.forEach(file=>body.append("photo",file));
        setBusy("Uploading "+files.length+" photos…");
        await api("/rooms/"+result.id+"/photo",{method:"POST",body});
      }else if(remove)await api("/rooms/"+result.id+"/photo",{method:"DELETE"});
      await done();
    }catch(err){setError((stored?"Listing saved. Photo changes failed. Retry here. ":"")+err.message)}
    finally{setBusy("")}
  }
  function input(name,label,type="text",fallback="",extra={}){
    return <label className="field">{label}<input name={name} type={type} required defaultValue={room[name]??fallback} {...extra}/></label>
  }
  function select(name,label,values,initial){
    return <label className="field">{label}<select name={name} defaultValue={room[name]||initial} required>
      {values.map(value=><option key={value}>{value}</option>)}</select></label>
  }
  return <form className="modal-form vacancy" onSubmit={submit}>
    <fieldset disabled={!!busy}><legend><Home size={19}/> About the home</legend>
    <div className="source-choice">{["TENANT","OWNER"].map(v=><label key={v}><input type="radio" name="listedBy" value={v}
      defaultChecked={room.listedBy==="OWNER"?v==="OWNER":v==="TENANT"}/>{v==="TENANT"?"I live here":"I own this home"}</label>)}</div>
    {input("title","Listing title","text","",{maxLength:140,placeholder:"Sunny room near the metro"})}
    <div className="form-grid">
      {input("area","Neighbourhood","text","",{maxLength:100})}{input("city","City","text","",{maxLength:80})}
      {select("type","Room type",["Private room","Shared room","Entire flat"])}
      {select("furnishing","Furnishing",furnishing,"Unspecified")}
    </div>
    <label className="field">Description<textarea name="description" required rows="3" defaultValue={room.description} maxLength={1000} placeholder="Describe the space. Leave out street addresses and personal contact details."/></label>
    </fieldset>
    <Picker room={room}/>
    <fieldset disabled={!!busy}><legend>Costs and availability</legend><div className="form-grid">
      {input("rent","Rent per person (₹/mo)","number","",{min:1000,max:500000})}
      {input("deposit","Deposit (₹)","number",0,{min:0,max:2000000})}
      {input("maintenance","Maintenance (₹/mo)","number",0,{min:0,max:500000})}
      {input("available","Available from","date")}
      {input("occupants","Current occupants","number",1,{min:0,max:100})}
      {input("vacancies","Vacancies","number",1,{min:1,max:100})}
    </div></fieldset>
    <fieldset disabled={!!busy}><legend>Facilities</legend>
      <div className="facility-grid">{facilities.map(item=><Amenity key={item} item={item} room={room}/>)}</div>
    </fieldset>
    <fieldset disabled={!!busy}><legend>Living together</legend>
      <div className="form-grid">{Object.entries(fields).map(([key,label])=><label key={key} className="field">{label}
        <select name={key} defaultValue={room[key]||""}><option value="">No preference</option>{options[key].map(v=><option key={v}>{v}</option>)}</select></label>)}</div>
      <label className="field">House rules<textarea name="houseRules" defaultValue={room.houseRules} maxLength={1000} rows="3"/></label>
    </fieldset>
    <fieldset disabled={!!busy}><legend><Camera size={19}/> Home photos</legend>
      {room.photoCount>0&&<><Gallery room={room}/><label><input type="checkbox" disabled={!!files.length} checked={remove} onChange={e=>setRemove(e.target.checked)}/> Remove existing gallery</label></>}
      <label className="field">{room.photoCount?"Replace gallery":"Add photos"} · up to 8 JPEG or PNG files, 2 MB each
        <input type="file" multiple accept="image/jpeg,image/png" onChange={choose}/></label>
      <small>First photo is the cover. Keep faces, documents and exact addresses out of frame.</small>
      <div className="preview-grid">{urls.map((url,i)=><div key={url}><img src={url} alt={"Photo "+(i+1)}/>
        <button type="button" aria-label="Move earlier" disabled={!i} onClick={()=>move(i,-1)}><ArrowLeft size={16}/></button>
        <button type="button" aria-label="Remove" onClick={()=>setFiles(files.filter((_,n)=>i!==n))}><X size={16}/></button>
        <button type="button" aria-label="Move later" disabled={i===files.length-1} onClick={()=>move(i,1)}><ArrowRight size={16}/></button>
      </div>)}</div>
    </fieldset>
    <p className="info-note">Confirm permission to list. New listings and edits go through moderation before publication.</p>
    {error&&<p role="alert">{error}</p>}
    <button disabled={!!busy} className="btn">{busy||(savedId?"Save changes":"Submit vacancy")}</button>
  </form>
}

function Amenity({item,room}){
  const [value,setValue]=useState(split(room.facilities).includes(item)?"included":split(room.paidFacilities).includes(item)?"paid":"");
  return <label>{item}<select value={value} onChange={e=>setValue(e.target.value)}>
    <option value="">Unavailable</option><option value="included">Included</option><option value="paid">Extra cost</option>
  </select>{value&&<input type="hidden" name={value} value={item}/>}</label>
}
