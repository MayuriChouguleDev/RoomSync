import React,{useState} from "react";

export function VisitRequest({room,connection,api,done}){
  const [error,setError]=useState("");
  if(!connection)return <p>Connect first to schedule a visit or video tour.</p>;
  return <form className="visit-request" onSubmit={async e=>{
    e.preventDefault();const form=new FormData(e.currentTarget);
    try{await api("/visits",{method:"POST",body:{roomId:room.id,connectionId:connection.id,
      starts:new Date(form.get("starts")).getTime(),mode:form.get("mode")}});done()}catch(e){setError(e.message)}
  }}>
    <label className="field">Visit time (your local time)<input required name="starts" type="datetime-local"/></label>
    <label className="field">Visit format<select name="mode"><option value="IN_PERSON">In person</option><option value="VIDEO">Video tour</option></select></label>
    <button className="btn outline">Request visit</button>{error&&<p role="alert">{error}</p>}
  </form>
}
export function Visits({me,api,items,load,rtc,notify}){
  async function change(v,action,extra={}){
    try{await api("/visits/"+v.id,{method:"PUT",body:{action,revision:v.revision,...extra}});await load();notify("Visit updated")}
    catch(e){notify(e.message,"error");load()}
  }
  return <section className="visits"><div className="page-heading"><h1>Property visits</h1><button className="btn outline" onClick={load}>Refresh</button></div>
  {!items.length&&<p>Request a visit from a listing after connecting with its host.</p>}
  {items.map(v=>{
    const open=v.starts>Date.now()&&["REQUESTED","ACCEPTED"].includes(v.state);
    const accepted=v.state==="ACCEPTED"&&v.starts+3600000>Date.now();
    return <article className="panel" key={v.id}><small>{v.mode==="VIDEO"?"Video tour":"In person"} · {v.state}</small>
      <h2>{v.title}</h2><p>{new Date(v.starts).toLocaleString()} · 1 hour</p>
      {open&&<div className="vac-actions">
        {v.state==="REQUESTED"&&v.proposedBy!==me.id&&<>
          <button className="btn" onClick={()=>change(v,"ACCEPT")}>Accept visit</button>
          <button className="btn outline" onClick={()=>change(v,"DECLINE")}>Decline visit</button></>}
        <button className="btn outline" onClick={()=>change(v,"CANCEL")}>Cancel visit</button>
        <form onSubmit={e=>{e.preventDefault();change(v,"RESCHEDULE",{starts:new Date(e.currentTarget.elements.time.value).getTime()})}}>
          <label className="field">New time<input required name="time" type="datetime-local"/></label>
          <button className="link-btn">Reschedule</button></form>
      </div>}
      {accepted&&v.mode==="VIDEO"&&<button className="btn" disabled={!rtc.ready} onClick={()=>rtc.ring(v.connectionId,true)}>Start video tour</button>}
      {accepted&&v.mode==="IN_PERSON"&&v.ownerId===me.id&&<form onSubmit={e=>{
        e.preventDefault();const address=e.currentTarget.elements.address.value;change(v,"ADDRESS",{address});e.currentTarget.reset()
      }}><label className="field">Meeting address for this visitor only<input name="address" required maxLength={300}/></label>
        <button className="btn">Approve address sharing</button>
        {v.address&&<button type="button" className="btn outline" onClick={()=>change(v,"ADDRESS")}>Revoke address</button>}</form>}
      {accepted&&v.address&&<p>{v.address} · <a target="_blank" rel="noreferrer" href={"https://www.google.com/maps/dir/?api=1&destination="+encodeURIComponent(v.address)}>Directions in Google Maps</a></p>}
    </article>
  })}</section>
}
