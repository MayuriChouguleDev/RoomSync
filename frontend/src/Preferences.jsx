import React from "react";
const choices={"wake": ["Before 7", "7 to 9", "After 9"], "hours": ["Day", "Evening", "Night", "Rotating"], "remote": ["Office", "Hybrid", "Home"], "chores": ["Rota", "As needed", "Paid help"], "drinking": ["Dry home", "Occasional", "Allowed"], "food": ["Separate meals", "Shared meals", "Separate cookware"], "noise": ["Quiet", "Moderate", "Lively"], "social": ["Independent", "Occasional hangouts", "Social household"], "occupancy": ["Private room", "Shared room"], "expenses": ["Equal split", "By usage", "Separate accounts"], "rules": ["Written agreement", "Informal agreement"]};
const names={wake:"Wake time",hours:"Working hours",remote:"Work location",chores:"Household chores",drinking:"Alcohol at home",food:"Kitchen preferences",noise:"Noise tolerance",social:"Social habits",occupancy:"Occupancy",expenses:"Shared costs",rules:"House rules",sleep:"Sleep",clean:"Cleaning",pet:"Pets",smoke:"Smoking",guests:"Guests",quiet:"Quiet hours",area:"Neighbourhood",moveIn:"Move within 7 days"};
export function Preferences({draft,change}){
  const required=Array.isArray(draft.mandatory)?draft.mandatory:(draft.mandatory||"").split(",").filter(Boolean);
  return <section className="panel"><h2>Household fit</h2>
    <label><input type="checkbox" checked={draft.discoverable!==false} onChange={e=>change("discoverable",e.target.checked)}/> Show my profile in flatmate discovery</label>
    <p>Listings and existing conversations remain visible when discovery is off.</p>
    <p>City and overlapping budgets are required. Leave optional answers blank to skip them.</p>
    <div className="form-grid">{Object.entries(choices).map(([key,list])=>
      <label key={key} className="field">{names[key]}<select value={draft[key]||""} onChange={e=>change(key,e.target.value)}>
        <option value="">Skip</option>{list.map(v=><option key={v}>{v}</option>)}</select></label>)}
      <label className="field">Give extra weight to<select value={draft.priority||""} onChange={e=>change("priority",e.target.value)}>
        <option value="">Standard weights</option>{Object.entries(names).map(([k,v])=><option value={k} key={k}>{v}</option>)}</select></label>
    </div>
    <fieldset className="intent"><legend>Must match</legend><div className="rule-list">
    {Object.entries(names).map(([k,v])=><label key={k}><input type="checkbox" checked={required.includes(k)} onChange={e=>change("mandatory",e.target.checked?[...required,k]:required.filter(x=>x!==k))}/>{v}</label>)}</div>
    <label><input type="checkbox" checked={!!draft.confirmed} onChange={e=>change("confirmed",e.target.checked)}/>I reviewed my lifestyle answers. Use them for matching.</label></fieldset>
  </section>
}
