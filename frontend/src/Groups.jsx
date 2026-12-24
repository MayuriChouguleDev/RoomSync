import React,{useEffect,useState} from "react";
const money=n=>"INR "+n.toLocaleString("en-IN");

function Chat({path,api}){
  const [messages,setMessages]=useState([]),[error,setError]=useState("");
  useEffect(()=>{
    let live=true;
    async function load(){
      try{const data=await api(path);if(live){setMessages(data);setError("")}}
      catch(e){if(live){setMessages([]);setError(e.message)}}
    }
    load();const timer=setInterval(load,5000);
    return ()=>{live=false;clearInterval(timer)};
  },[path]);
  return <div><div className="group-log" aria-live="polite">{messages.map(m=><p key={m.id}><b>{m.name}</b> {m.body} <small>{new Date(m.sentAt).toLocaleString()}</small></p>)}</div>
    <form className="chat-compose" onSubmit={async e=>{
      e.preventDefault();const form=e.currentTarget;
      try{await api(path,{method:"POST",body:{body:form.elements.message.value}});form.reset();setMessages(await api(path))}
      catch(e){setError(e.message)}
    }}><input required name="message" aria-label="Group message" maxLength={2000} placeholder="Write to everyone"/><button className="btn">Send</button></form>
    {error&&<p role="alert">{error}</p>}</div>
}

export function Groups({api,me,connections}){
  const [groups,setGroups]=useState(null),[error,setError]=useState(""),[chat,setChat]=useState(null);
  async function load(){try{setGroups(await api("/groups"));setError("")}catch(e){setError(e.message)}}
  useEffect(()=>{load()},[]);
  async function act(path,method="POST",body={}){
    try{await api(path,{method,body});await load();return true}
    catch(e){setError(e.message);return false}
  }
  return <section className="groups"><div className="page-heading"><h1>Find a home together</h1><button className="btn outline" onClick={load}>Refresh</button></div>
    <form className="panel" onSubmit={async e=>{
      e.preventDefault();const form=e.currentTarget;
      if(await act("/groups","POST",Object.fromEntries(new FormData(form))))form.reset()
    }}><h2>Start a group</h2><div className="form-grid">
      <label className="field">Group name<input required name="title" maxLength={80}/></label>
      <label className="field">People including you<input required name="capacity" type="number" min={2} max={8} defaultValue={3}/></label>
      <label className="field wide">Home preferences<input required name="preference" maxLength={240} placeholder="Two bedrooms near the metro"/></label>
    </div><button className="btn">Create group</button></form>
    {error&&<p role="alert">{error}</p>}
    {groups===null&&!error&&<p>Loading groups...</p>}
    {groups?.length===0&&<p>No invitations yet. Start a group and invite your connections.</p>}
    {groups?.map(g=>{
      const base="/groups/"+g.id,admin=g.leader===me.id,invite=g.membership==="INVITED";
      const remove=id=>act(base+"/members/"+id,"DELETE");
      return <article className="panel" key={g.id}><h2>{g.title}</h2><p>{g.preference}</p>
        {invite&&!g.restricted&&<><p>Joining shares your name and budget range with members.</p><button className="btn" onClick={()=>act(base+"/accept")}>Join group</button></>}
        {g.members&&<>
          <p>{g.members.length}/{g.capacity} members - {g.members.length===g.capacity?"Full":"Looking for flatmates"}</p>
          <div className="fit"><b>{money(g.minimum)} to {money(g.maximum)} per month together</b>
          <p>{g.conflicts?"Requirements have changed. Review preferences.":g.score!=null?g.score+"% across "+g.pairs+" scored pairs":"Awaiting comparable answers"}</p></div>
          {g.members.map(m=><p key={m.id}>{m.name} {m.id===g.leader?"(admin)":""} - {money(m.minBudget)} to {money(m.maxBudget)}
           {admin&&m.id!==me.id&&<button className="link-btn" onClick={()=>remove(m.id)}>Remove</button>}</p>)}
          {admin&&<div className="vac-actions">{connections.filter(c=>c.status==="ACCEPTED"&&!g.members.some(m=>m.id===c.person.id)).map(c=>{
            const invited=g.pending.some(p=>p.memberId===c.person.id);
            return <button className="btn outline" key={c.id} disabled={!invited&&g.members.length>=g.capacity}
             onClick={()=>invited?remove(c.person.id):act(base+"/invite/"+c.person.id)}>{invited?"Cancel invitation for ":"Invite "}{c.person.name}</button>
          })}</div>}
          <button className="btn" onClick={()=>setChat(chat===g.id?null:g.id)}>{chat===g.id?"Close chat":"Group chat"}</button>
          {chat===g.id&&<Chat path={base+"/chat"} api={api}/>}
        </>}
        <button className="btn outline" onClick={()=>remove(me.id)}>{invite?"Decline":"Leave group"}</button>
      </article>
    })}
  </section>
}
