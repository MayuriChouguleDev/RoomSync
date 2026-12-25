import {usePrivate} from "./Private.jsx";
import {Visits,VisitRequest} from "./Visits.jsx";
import {DiscoveryMap,configureMaps} from "./Maps.jsx";
import {Groups} from "./Groups.jsx";
import {Preferences} from "./Preferences.jsx";
import {VacancyForm, Gallery, RoomFacts, Intentions, intentions, facilities, source} from "./vacancies.jsx";
import React, { useState, useEffect, useMemo, useRef } from "react";
import { createRoot } from "react-dom/client";
import {
  House,
  UsersRound,
  Search,
  Bookmark,
  MessageCircle,
  ClipboardList,
  UserRound,
  ArrowUpRight,
  MapPin,
  Wallet,
  CalendarDays,
  Sparkles,
  ShieldCheck,
  Moon,
  Brush,
  CigaretteOff,
  PawPrint,
  ChevronRight,
  SlidersHorizontal,
  X,
  Plus,
  Menu,
  Send,
  Check,
  Bell,
  LogOut,
  Settings,
  ArrowRight,
  Heart,
  CheckCircle2,
  Clock,
  Building2,
  AlertTriangle,
  MoreHorizontal,
  Pencil,
  Trash2,
  RefreshCw,
  Sofa,
  ArrowLeft,
  Info,
  FileText,
  LoaderCircle,
  Flag,
  Shield,
  ChevronDown,
  CreditCard,
} from "lucide-react";
import "./styles.css";
import {BillingPage,AdminPanel} from "./marketplace.jsx";

let csrf = "";
const api = async (path, { method = "GET", body, headers={} } = {}) => {
  let res = await fetch("/api" + path, {
    method,
    headers: { ...headers,
      ...(body instanceof FormData ? {} : { "Content-Type": "application/json" }),
      ...(csrf ? { "X-CSRF-Token": csrf } : {}),
    },
    ...(body !== undefined ? { body: body instanceof FormData ? body : JSON.stringify(body) } : {}),
  });
  let data = await res.json().catch(() => ({}));
  if (!res.ok)
    throw Error(data.message || "Request failed (" + res.status + ")");
  if (data.csrf) csrf = data.csrf;
  return data;
};
const money = (v) => "₹" + Number(v || 0).toLocaleString("en-IN");
const dateLabel = (v) =>
  v
    ? new Date(v + "T12:00:00").toLocaleDateString("en-IN", {
        day: "numeric",
        month: "short",
      })
    : "Flexible";
const options = {
  looking: ["Find a flatmate", "Find a room", "Have a spare room"],
  sleep: ["Early bird", "Night owl", "Flexible"],
  clean: ["Daily tidy", "Weekly clean", "Flexible"],
  smoke: ["No smoking", "Smoker", "Smoking outside OK"],
  pet: ["Pet-friendly", "Has a pet", "Pet-free required"],
  guests: ["Occasional guests", "Frequent guests", "Rarely host"],
  quiet: ["Quiet after 10 PM", "Quiet after midnight", "Flexible"],
};
const nav = [
  ["home", "Overview", House],
  ["discover", "Find flatmates", UsersRound],
  ["rooms", "Find a room", Building2],
  ["saved", "Saved profiles", Bookmark],
  ["visits","Visits",CalendarDays],
  ["groups","Groups",UsersRound],
  ["messages", "Messages", MessageCircle],
  ["agreements", "House agreements", ClipboardList],
  ["billing", "Plans & billing", CreditCard],
];
const areaOptions = [
  "All areas",
  "Koramangala",
  "HSR Layout",
  "Indiranagar",
  "Whitefield",
  "Electronic City",
  "Marathahalli",
  "Other",
];
const colors = ["sun", "green", "blue", "plum", "sand", "rose"];
function Avatar({ person, size = "normal" }) {
  let name = person?.name || "You";
  let initials = name
    .split(/\s+/)
    .slice(0, 2)
    .map((s) => s[0]?.toUpperCase())
    .join("");
  return (
    <span
      className={
        "avatar " +
        colors[Math.abs(Number(person?.id || 1)) % colors.length] +
        " " +
        size
      }
    >
      {initials}
    </span>
  );
}
function Button({ children, variant = "", className = "", ...rest }) {
  return (
    <button className={"btn " + variant + " " + className} {...rest}>
      {children}
    </button>
  );
}
function Empty({ icon: Icon = Search, title, text, action }) {
  return (
    <div className="empty">
      <span className="empty-icon">
        <Icon size={30} />
      </span>
      <h3>{title}</h3>
      <p>{text}</p>
      {action}
    </div>
  );
}
function Field({ label, children, wide = false, hint }) {
  return (
    <label className={"field " + (wide ? "wide" : "")}>
      <span>{label}</span>
      {hint && <small className="field-hint">{hint}</small>}
      {children}
    </label>
  );
}
function Select({ value, onChange, items, label }) {
  return (
    <select
      aria-label={label}
      value={value}
      onChange={(e) => onChange(e.target.value)}
    >
      {items.map((item) => (
        <option key={item}>{item}</option>
      ))}
    </select>
  );
}
function Modal({ title, children, onClose, wide = false }) {
  const box = useRef();
  useEffect(() => {
    const before = document.activeElement;
    box.current?.focus();
    const listener = (e) => {
      if (e.key === "Escape") onClose();
      if (e.key === "Tab") {
        const focusable = box.current?.querySelectorAll(
          'button:not(:disabled),input,select,textarea,[tabindex="0"]',
        );
        if (!focusable?.length) return;
        let first = focusable[0],
          last = focusable[focusable.length - 1];
        if (e.shiftKey && document.activeElement === first) {
          e.preventDefault();
          last.focus();
        } else if (!e.shiftKey && document.activeElement === last) {
          e.preventDefault();
          first.focus();
        }
      }
    };
    document.addEventListener("keydown", listener);
    document.body.style.overflow = "hidden";
    return () => {
      document.removeEventListener("keydown", listener);
      document.body.style.overflow = "";
      before?.focus();
    };
  }, [onClose]);
  return (
    <div className="modal-backdrop" onClick={onClose}>
      <section
        className={"modal " + (wide ? "modal-wide" : "")}
        role="dialog"
        aria-modal="true"
        aria-label={title}
        ref={box}
        tabIndex={-1}
        onClick={(e) => e.stopPropagation()}
      >
        <header>
          <h2>{title}</h2>
          <button
            className="icon-btn"
            onClick={onClose}
            aria-label="Close dialog"
          >
            <X size={22} />
          </button>
        </header>
        {children}
      </section>
    </div>
  );
}
function Score({ match }) {
  return (
    <span className={"score " + (!match?.eligible ? "conflict" : "")}>
      <Sparkles size={13} />
      {match?.eligible ? match.scorable ? match.score + "% match" : "Limited answers" : "Deal-breaker"}
    </span>
  );
}
function MatchCard({ person, onSave, onDetail, onConnect }) {
  let m = person.match;
  return (
    <article className="person-card">
      <div className="card-top">
        <Score match={m} />
        <button
          className={"icon-btn save " + (person.saved ? "is-saved" : "")}
          title={person.saved ? "Remove from saved" : "Save profile"}
          aria-label={person.saved ? "Remove from saved" : "Save profile"}
          onClick={() => onSave(person)}
        >
          <Bookmark size={19} fill={person.saved ? "currentColor" : "none"} />
        </button>
      </div>
      <div className="person-main">
        <Avatar person={person} size="large" />
        <div>
          <h3>
            {person.name}, {person.age}{person.reviewed?" / Profile content reviewed":""}
          </h3>
          <p>{person.occupation}</p>
          {person.sample && (
            <span className="sample-label">Sample profile</span>
          )}
        </div>
      </div>
      <div className="person-location">
        <MapPin size={15} />
        {person.area}, {person.city}
      </div>
      <div className="person-location">
        <Wallet size={15} />
        {money(person.minBudget)} – {money(person.maxBudget)} <span>/mo</span>
      </div>
      <div className="tags">
        <span>
          <Moon size={13} />
          {person.sleep}
        </span>
        <span>
          <Brush size={13} />
          {person.clean}
        </span>
        <span>
          <CigaretteOff size={13} />
          {person.smoke}
        </span>
      </div>
      <p className="card-note">
        {m?.eligible ? (
          <>
            <CheckCircle2 size={15} />
            {m.factors.find((x) => x.score === 100)?.detail ||
              "Preferences align"}
          </>
        ) : (
          <>
            <AlertTriangle size={15} />
            {m.conflicts[0]}
          </>
        )}
      </p>
      <div className="card-actions">
        <Button variant="outline" onClick={() => onDetail(person)}>
          View profile
        </Button>
        <Button onClick={() => onConnect(person)}>
          Connect <ArrowRight size={15} />
        </Button>
      </div>
    </article>
  );
}
function RoomCard({ room, me, onDetail }) {
  return (
    <article className="room-card">
      <button
        className="room-img"
        onClick={() => onDetail(room)}
        aria-label={`View ${room.title} · ${room.featured?"Featured listing":room.sample?"Sample room":room.image.startsWith("/api/")?"Property photo":"Illustrative photo"} ${money(room.rent)}/mo`}
      >
        <img
          src={room.image}
          alt={room.image.startsWith("/api/") ? "Uploaded room photo" : "Illustrative apartment interior"}
          loading="lazy"
        />
        <span aria-hidden="true" className="room-pill">
          {room.featured ? "Featured listing" : room.sample ? "Sample room" : room.image.startsWith("/api/") ? "Property photo" : "Illustrative photo"}
        </span>
        <span aria-hidden="true" className="room-price">
          {money(room.rent)}
          <small>/mo</small>
        </span>
      </button>
      <div className="room-content">
        <span className="muted small">
          {source(room)} · {room.type} · {!room.active ? room.vacancyState : room.reviewState==="PENDING" ? "Awaiting review" : room.reviewState==="REJECTED" ? "Not approved" : "Available"}
        </span>
        <h3>{room.title}</h3>
        {room.distanceM!=null&&<p>About {(room.distanceM/1000).toFixed(1)} km away</p>}
        <p>
          <MapPin size={14} /> {room.area}, {room.city}
        </p>
        <p>
          <CalendarDays size={14} /> Available {dateLabel(room.available)}
        </p>
        <div className="room-footer">
          <span>
            Deposit <b>{money(room.deposit)}</b>
          </span>
          <button className="link-btn" onClick={()=>onDetail(room)}>{room.ownerId===me.id?"Manage":"Details"} <ArrowUpRight size={15}/></button>
        </div>
      </div>
    </article>
  );
}
function Auth({onDone,onDemo,error,initialRegister,config,resetToken,onClearReset}){
 const [register,setRegister]=useState(!!initialRegister),[busy,setBusy]=useState(false),[err,setErr]=useState(error||""),[forgot,setForgot]=useState(false),[message,setMessage]=useState("");
 const mode=resetToken?"reset":forgot?"forgot":register?"register":"login";
 async function submit(e){e.preventDefault();let data=Object.fromEntries(new FormData(e.target));setBusy(true);setErr("");setMessage("");
 try{if(mode==="reset"){const r=await api("/auth/reset",{method:"POST",body:{token:resetToken,password:data.password}});setMessage(r.message);onClearReset();setRegister(false)}
 else if(mode==="forgot"){const r=await api("/auth/forgot",{method:"POST",body:{email:data.email}});setMessage(r.message);setForgot(false)}
 else{if(mode==="register")data.acceptTerms=data.acceptTerms==="on";onDone(await api("/auth/"+mode,{method:"POST",body:data}))}}
 catch(e){setErr(e.message)}finally{setBusy(false)}}
 return (<div className="auth-page"><div className="auth-photo"><img src="/images/living.jpg" alt="Warm, sunlit shared living room"/><div>
 <div className="brand brand-white"><div className="brand-mark"><House size={23}/><span/></div>roomsync<span>.</span></div>
 <h1>Good homes start with good people.</h1><p>Find flatmates who fit your lifestyle, not just your budget. Make better decisions with explainable matching and clear household expectations.</p></div></div>
 <main className="auth-form"><div className="brand"><div className="brand-mark"><House size={23}/><span/></div>roomsync<span>.</span></div>
 <h1>{mode==="reset"?"Reset your password":mode==="forgot"?"Forgot password?":register?"Create your account":"Welcome home"}</h1>
 <p>{mode==="reset"?"Choose a strong new password.":mode==="forgot"?"Enter your email and we will send you a reset link.":register?"Set up your lifestyle profile and find your kind of people.":"Sign in to continue your flatmate search."}</p>
 <form onSubmit={submit}>{mode==="register"&&<Field label="Full name"><input name="name" required maxLength={100} placeholder="Your name" autoComplete="name"/></Field>}
 {mode!=="reset"&&<Field label="Email"><input name="email" type="email" required placeholder="you@example.com" autoComplete="email"/></Field>}
 {mode!=="forgot"&&<Field label={mode==="reset"?"New password":"Password"}><input name="password" type="password" minLength={8} maxLength={72} required placeholder="At least 8 characters" autoComplete={mode==="login"?"current-password":"new-password"}/></Field>}
 {mode==="register"&&<label className="consent-check"><input name="acceptTerms" type="checkbox" required/>I agree to the <a href="/legal.html#terms" target="_blank" rel="noreferrer">terms</a> and <a href="/legal.html#privacy" target="_blank" rel="noreferrer">privacy notice</a>. I am at least 18 years old.</label>}
 {err&&<p className="error-text">{err}</p>}{message&&<div className="info-note">{message}</div>}
 <Button disabled={busy}>{busy?<LoaderCircle className="spin" size={18}/>:mode==="reset"?"Update password":mode==="forgot"?"Send reset link":mode==="register"?"Create account":"Sign in"}<ArrowRight size={17}/></Button></form>
 {mode==="login"&&config?.mailEnabled&&<button className="link-btn" onClick={()=>{setForgot(true);setErr("")}}>Forgot your password?</button>}
 <button className="link-btn" onClick={()=>{if(mode==="reset")onClearReset();else if(mode==="forgot")setForgot(false);else setRegister(!register);setErr("")}}>{mode==="forgot"||mode==="reset"?"Back to sign in":register?"Already have an account? Sign in":"New here? Create an account"}</button>
 {config?.demoEnabled&&<><div className="separator"><span/>or<span/></div><Button variant="outline" onClick={onDemo}>Explore sample workspace <ArrowUpRight size={17}/></Button><small>Demo includes fictional profiles and illustrative listings.</small></>}
 <div className="auth-links"><a href="/legal.html#privacy" target="_blank" rel="noreferrer">Privacy</a><a href="/legal.html#terms" target="_blank" rel="noreferrer">Terms</a><a href="/legal.html#billing" target="_blank" rel="noreferrer">Billing</a>{config?.contactEmail&&<a href={"mailto:"+config.contactEmail}>Support</a>}</div>
 </main></div>
 )}
function ProfileEditor({ me, onSave }) {
  let [draft, setDraft] = useState({ ...me });
  useEffect(() => setDraft({ ...me }), [me]);
  let change = (k, v) => setDraft((prev) => ({ ...prev, [k]: v }));
  return (
    <form
      className="profile-edit"
      onSubmit={(e) => {
        e.preventDefault();
        onSave({...draft,mandatory:Array.isArray(draft.mandatory)?draft.mandatory:(draft.mandatory||"").split(",").filter(Boolean),intentions:Array.isArray(draft.intentions)?draft.intentions:(draft.intentions||draft.looking).split(",")});
      }}
    >
      <section className="panel">
        <div className="section-head">
          <div>
            <h2>Personal details</h2>
            <p>How people will see you in their matches.</p>
          </div>
          <Avatar person={draft} size="large" />
        </div>
        <div className="form-grid">
          <Field label="Name">
            <input
              required
              value={draft.name}
              onChange={(e) => change("name", e.target.value)}
              maxLength={100}
            />
          </Field>
          <Field label="Age">
            <input
              required
              type="number"
              min={18}
              max={100}
              value={draft.age}
              onChange={(e) => change("age", e.target.value)}
            />
          </Field>
          <Field label="Occupation">
            <input
              required
              value={draft.occupation}
              onChange={(e) => change("occupation", e.target.value)}
            />
          </Field>
          <Intentions draft={draft} change={change}/>
          <Field label="About me" wide>
            <textarea
              rows={3}
              value={draft.bio}
              maxLength={1000}
              onChange={(e) => change("bio", e.target.value)}
              placeholder="Tell future flatmates a little about yourself."
            />
          </Field>
        </div>
      </section>
      <section className="panel">
        <h2>Location & budget</h2>
        <div className="form-grid">
          <Field label="City">
            <input
              required
              value={draft.city}
              onChange={(e) => change("city", e.target.value)}
            />
          </Field>
          <Field label="Preferred area">
            <input
              required
              value={draft.area}
              onChange={(e) => change("area", e.target.value)}
            />
          </Field>
          <Field label="Minimum budget (₹)">
            <input
              type="number"
              required
              min={1000}
              max={200000}
              value={draft.minBudget}
              onChange={(e) => change("minBudget", e.target.value)}
            />
          </Field>
          <Field label="Maximum budget (₹)">
            <input
              type="number"
              required
              min={draft.minBudget}
              max={200000}
              value={draft.maxBudget}
              onChange={(e) => change("maxBudget", e.target.value)}
            />
          </Field>
          <Field label="Move-in date">
            <input
              type="date"
              required
              value={draft.moveIn}
              onChange={(e) => change("moveIn", e.target.value)}
            />
          </Field>
        </div>
      </section>
      <section className="panel">
        <h2>How you actually live</h2>
        <p className="muted">
          These preferences power your explainable matches.
        </p>
        <div className="form-grid">
          {[
            ["sleep", "Sleep schedule", "When do you usually go to bed?"],
            [
              "clean",
              "Cleaning habits",
              "How often do you tidy shared spaces?",
            ],
            ["smoke", "Smoking", "What works for you at home?"],
            ["pet", "Pets", "Would you live with an animal?"],
            ["guests", "Visitors", "How often do friends stay or visit?"],
            ["quiet", "Quiet hours", "When should noise stop at home?"],
          ].map(([k, l, h]) => (
            <Field key={k} label={l} hint={h}>
              <Select
                items={options[k]}
                value={draft[k]}
                onChange={(v) => change(k, v)}
              />
            </Field>
          ))}
        </div>
      </section>
      <Preferences draft={draft} change={change}/>
      <Button className="save-profile">
        <Check size={17} /> Save profile
      </Button>
    </form>
  );
}
const defaultRules =
  "Rent and deposit: Agree on each person’s contribution and due date.\n\nUtilities: Decide how electricity, Wi-Fi and groceries are split.\n\nCleaning: Set a realistic cleaning schedule.\n\nGuests: Discuss overnight visitors in advance.\n\nQuiet hours: Agree on noise expectations.\n\nMove-out: Discuss notice, replacements and deposit return.";
function App() {
  const [publicConfig,setPublicConfig]=useState({demoEnabled:false}),[resetToken,setResetToken]=useState(""),[remoteProfiles,setRemoteProfiles]=useState(null),[searching,setSearching]=useState(false);
  const [authRegister, setAuthRegister] = useState(false),
    [me, setMe] = useState(null),
    [loading, setLoading] = useState(true),
    [initError, setInitError] = useState(""),
    [page, setPage] = useState("home"),
    [people, setPeople] = useState([]),
    [rooms, setRooms] = useState([]),
    [connections, setConnections] = useState([]),
    [agreements, setAgreements] = useState([]),
    [messages, setMessages] = useState([]),
    [activeChat, setActiveChat] = useState(null),
    [modal, setModal] = useState(null),
    [toast, setToast] = useState(null),
    [area, setArea] = useState("All areas"),
    [filter, setFilter] = useState("All profiles"),
    [query, setQuery] = useState(""),
    [maxRent, setMaxRent] = useState("Any budget"),
    [showNav, setShowNav] = useState(false),
    [roomQuery, setRoomQuery] = useState(""),
    [roomArea, setRoomArea] = useState("All areas"),
    [chatText, setChatText] = useState(""),
    [busy, setBusy] = useState(false);
  const notify = (text, type = "success") => {
    setToast({ text, type });
    clearTimeout(window.toastTimer);
    window.toastTimer = setTimeout(() => setToast(null), 4200);
  };
  const fail = (e) => notify(e.message, "error");
  const enabled=!!me&&!me.guest&&me.role==="USER"&&(!publicConfig.requireEmail||me.emailVerified);
  const rtc=usePrivate(me,csrf,api,connections,notify,enabled);
  const [visits,setVisits]=useState([]),[visitAlert,setVisitAlert]=useState(false);
  const visitVersion=useRef(null);
  async function loadVisits(){
    if(!enabled)return;
    try{
      const data=await api("/visits");
      const version=data.map(v=>v.id+"-"+v.revision).join(",");
      if(visitVersion.current!==null&&version!==visitVersion.current&&page!=="visits"){
        setVisitAlert(true);notify("Visit updated. Check Visits.");
      }
      visitVersion.current=version;setVisits(data);
    }catch(e){setVisits([]);if(page==="visits")fail(e)}
  }
  useEffect(()=>{
    if(!enabled){setVisits([]);visitVersion.current=null;return}
    if(page==="visits")setVisitAlert(false);
    loadVisits();
    const timer=setInterval(()=>{loadVisits();rtc.refreshMissed()},20000);
    return ()=>clearInterval(timer)
  },[enabled,me?.id,page]);
  const handleLogin = async (data) => {
    setAuthRegister(false);
    setMe(data.profile);
    setPage(data.profile.role==="ADMIN"?"admin":!data.profile.profileComplete&&!data.profile.guest?"profile":"home");
    setActiveChat(null);
    setInitError("");
    sessionStorage.removeItem("roomsyncSignedOut");
  };
  const startDemo = async () => {
    setLoading(true);
    try {
      await handleLogin(await api("/auth/demo", { method: "POST", body: {} }));
    } catch (e) {
      setInitError(e.message);
    } finally {
      setLoading(false);
    }
  };
  useEffect(()=>{(async()=>{try{
    let c=await api("/public/config");configureMaps(c);setPublicConfig(c);
    const params=new URLSearchParams(location.search),verify=params.get("verify"),reset=params.get("reset");
    if(verify||reset)history.replaceState(null,"",location.pathname);
    if(verify){try{const r=await api("/auth/verify",{method:"POST",body:{token:verify}});setInitError(r.message)}catch(e){setInitError(e.message)}}
    if(reset){setResetToken(reset);return}
    try{await handleLogin(await api("/me"))}catch{}
  }catch(e){setInitError(e.message)}finally{setLoading(false)}})()},[]);
  const refresh = async () => {
    try {
      let [p, r, c, a] = await Promise.all([
        api("/matches"),
        api("/rooms"),
        api("/connections"),
        api("/agreements"),
      ]);
      setPeople(p);
      setRooms(r);
      setConnections(c);
      setAgreements(a);
    } catch (e) {
      fail(e);
    }
  };
  useEffect(() => {
    if (me && (!publicConfig.requireEmail || me.emailVerified)) refresh();
  }, [me?.id, me?.emailVerified]);
  const [older,setOlder]=useState(false);
  const [inboxQuery,setInboxQuery]=useState("");
  const syncRef=useRef(null);
  useEffect(()=>{
    if(!me||publicConfig.requireEmail&&!me.emailVerified)return;
    let socket,timer,live=true;
    function open(){
      socket=new WebSocket((location.protocol==="https:"?"wss://":"ws://")+location.host+"/api/inbox-events");
      socket.onmessage=()=>{if(live)syncRef.current?.(false)};
      socket.onclose=()=>{if(live)timer=setTimeout(open,15000)};
    }
    open();
    return ()=>{live=false;clearTimeout(timer);socket.close()};
  },[me?.id,me?.emailVerified]);
  const conversationRef=useRef(null);
  conversationRef.current=activeChat;
  function mergeMessages(batch){
    setMessages(old=>Array.from(new Map([...old,...batch].map(m=>[m.id,m])).values()).sort((a,b)=>a.id-b.id));
  }
  useEffect(() => {
    setMessages([]); setOlder(false);setChatText("");
    if (!me || publicConfig.requireEmail&&!me.emailVerified) return;
    let live=true;
    async function sync(initial){
      if(!initial)loadVisits();
      try{
        const list=await api("/connections");
        if(!live)return;
        setConnections(list);
        if(!activeChat||page!=="messages")return;
        if(!list.some(c=>c.id===activeChat && c.status==="ACCEPTED")){setMessages([]);return}
        const batch=await api("/messages/"+activeChat);
        if(live){
          mergeMessages(batch);if(initial)setOlder(batch.length===50);
          if(document.visibilityState==="visible"&&batch.some(m=>m.sender!==me.id&&!m.readAt)){
            await api("/messages/"+activeChat+"/read/"+batch.at(-1).id,{method:"POST",body:{}});
            if(live)setConnections(old=>old.map(c=>c.id===activeChat?{...c,unread:0}:c));
          }
        }
      }catch(e){if(live && initial)fail(e)}
    }
    syncRef.current=sync;
    if(page==="messages")sync(true);
    const timer=setInterval(()=>sync(false),page==="messages"?6000:30000);
    return ()=>{live=false;clearInterval(timer)};
  },[me?.id,me?.emailVerified,page,activeChat]);
  const navigate = (p) => {
    setPage(p);
    setShowNav(false);
    window.scrollTo({ top: 0, behavior: "smooth" });
  };
  useEffect(()=>{
    const r=modal?.kind==="room"?modal.r:null;
    if(r&&me&&r.ownerId!==me.id)api("/rooms/"+r.id+"/open",{method:"POST",body:{}}).catch(()=>{});
  },[modal?.kind,modal?.r?.id,me?.id]);
  const saved = people.filter((p) => p.saved);
  const eligible = people.filter((p) => p.match.eligible);
  const chat = connections.find((c) => c.id === activeChat);
  useEffect(()=>{
    if(!me||page!=="discover")return;let cancelled=false;setSearching(true);
    const timer=setTimeout(async()=>{try{const params=new URLSearchParams({q:query,area:area==="All areas"?"":area,maxBudget:maxRent==="Any budget"?"0":maxRent});const p=await api("/matches?"+params);if(!cancelled)setRemoteProfiles(p)}catch(e){if(!cancelled)fail(e)}finally{if(!cancelled)setSearching(false)}},220);
    return()=>{cancelled=true;clearTimeout(timer)};
  },[me?.id,page,query,area,maxRent,people]);
  const filtered = useMemo(
    () =>
      (remoteProfiles||people).filter(
        (p) =>
          (filter === "All profiles" || p.match.scorable) &&
          (area === "All areas" || p.area === area) &&
          (maxRent === "Any budget" || p.minBudget <= Number(maxRent)) &&
          (!query ||
            [p.name, p.occupation, p.area, p.bio]
              .join(" ")
              .toLowerCase()
              .includes(query.toLowerCase())),
      ),
    [people, remoteProfiles, filter, area, maxRent, query],
  );
  const discoveryAreas = [
    ...new Set([
      ...areaOptions.filter((x) => x !== "Other"),
      ...people.map((p) => p.area),
    ]),
  ];
  const listingAreas = [
    ...new Set([
      ...areaOptions.filter((x) => x !== "Other"),
      ...rooms.map((r) => r.area),
    ]),
  ];
  const [showMap,setShowMap]=useState(false),[centre,setCentre]=useState(null),[radius,setRadius]=useState(5);
  const [mine,setMine]=useState(false),[facility,setFacility]=useState(""),[sourceFilter,setSourceFilter]=useState(""),
    [rentCap,setRentCap]=useState(""),[results,setResults]=useState([]),[roomLoading,setRoomLoading]=useState(false),
    [roomError,setRoomError]=useState(""),[offset,setOffset]=useState(0);
  useEffect(()=>{setOffset(0)},[mine,roomQuery,facility,sourceFilter,rentCap,roomArea,centre,radius]);
  useEffect(()=>{
    if(page!=="rooms"||!me)return;
    let live=true;setRoomLoading(true);setRoomError("");
    const timer=setTimeout(async()=>{
      try{
        const query=new URLSearchParams({q:roomQuery,facility,listedBy:sourceFilter,maxRent:rentCap||0,mine,offset,area:roomArea==="All areas"?"":roomArea});
        const headers={};
        if(centre&&!mine&&showMap){
          query.set("radius",radius);
          headers["X-Search-Lat"]=String(centre[0]);headers["X-Search-Lng"]=String(centre[1]);
        }
        const data=await api("/rooms?"+query,{headers});
        if(live)setResults(data);
      }catch(e){if(live){setResults([]);setRoomError(e.message)}}
      finally{if(live)setRoomLoading(false)}
    },200);
    return ()=>{live=false;clearTimeout(timer)};
  },[page,me?.id,rooms,roomQuery,roomArea,facility,sourceFilter,rentCap,mine,offset,centre,radius,showMap]);
  const shownRooms=results.filter(r=>mine||r.active&&r.reviewState==="APPROVED");
  async function save(p) {
    try {
      let r = await api("/favorites/" + p.id, { method: "POST", body: {} });
      setPeople((old) =>
        old.map((x) => (x.id === p.id ? { ...x, saved: r.saved } : x)),
      );
      setRemoteProfiles(old=>old?.map(x=>x.id===p.id?{...x,saved:r.saved}:x)||null);
      notify(r.saved ? "Profile saved" : "Profile removed");
    } catch (e) {
      fail(e);
    }
  }
  async function connect(p) {
    try {
      const c = await api("/connections/" + p.id, { method: "POST", body: {} });
      setModal(null);
      setConnections(await api("/connections"));
      setActiveChat(c.id);
      navigate("messages");
      notify(
        c.status === "ACCEPTED"
          ? "Connection ready"
          : "Connection request sent",
      );
    } catch (e) {
      fail(e);
    }
  }
  async function updateProfile(d) {
    try {
      let p = await api("/profile", { method: "PUT", body: d });
      setMe(p);
      await refresh();
      notify("Profile saved. Matches refreshed.");
    } catch (e) {
      fail(e);
    }
  }
  async function signOut() {
    try {
      await api("/auth/logout", { method: "POST", body: {} });
      sessionStorage.setItem("roomsyncSignedOut", "1");
      csrf = "";
      window.location.replace(location.pathname);
      setMe(null);setResults([]);setMine(false);setMessages([]);setActiveChat(null);
      setRemoteProfiles(null);
      setPeople([]);
      setRooms([]);
      setConnections([]);
      setAgreements([]);
      setModal(null);
    } catch (e) {
      fail(e);
    }
  }
  async function changeVacancy(r,state){
    if(state==="DELETED"&&!window.confirm("Delete this listing? You will no longer see it in My listings."))return;
    setBusy(true);
    try{
      const path="/rooms/"+r.id;
      await api(state==="DELETED"?path:path+"/state",state==="DELETED"?{method:"DELETE"}:{method:"PUT",body:{state}});
      setModal(null);await refresh();notify("Listing updated");
    }catch(e){fail(e)}finally{setBusy(false)}
  }
  async function submitAgreement(e, a) {
    e.preventDefault();
    setBusy(true);
    try {
      await api("/agreements" + (a?.id ? "/" + a.id : ""), {
        method: a?.id ? "PUT" : "POST",
        body: Object.fromEntries(new FormData(e.target)),
      });
      setModal(null);
      await refresh();
      notify("Household agreement draft saved");
    } catch (e) {
      fail(e);
    } finally {
      setBusy(false);
    }
  }
  async function deleteAgreement(a) {
    if (!window.confirm("Delete this draft?")) return;
    try {
      await api("/agreements/" + a.id, { method: "DELETE" });
      await refresh();
      notify("Draft deleted");
    } catch (e) {
      fail(e);
    }
  }
  async function send(e) {
    e.preventDefault();
    if (!chatText.trim() || !activeChat) return;
    setBusy(true);
    try {
      let m = await api("/messages/" + activeChat, {
        method: "POST",
        body: { body: chatText },
      });
      if(conversationRef.current!==activeChat)return;
      setMessages((old) =>
        old.some((x) => x.id === m.id) ? old : [...old, m],
      );
      setChatText("");
      setConnections(await api("/connections"));
    } catch (e) {
      fail(e);
    } finally {
      setBusy(false);
    }
  }
  async function respond(accept) {
    try {
      await api("/connections/" + activeChat + "/respond", {
        method: "POST",
        body: { accept },
      });
      setConnections(await api("/connections"));
      notify(accept ? "Request accepted" : "Request declined");
    } catch (e) {
      fail(e);
    }
  }
  async function block(p) {
    if (
      !window.confirm(
        "Block " +
          p.name +
          "? They will no longer appear in discovery or messages.",
      )
    )
      return;
    try {
      await api("/block/" + p.id, { method: "POST", body: {} });
      setModal(null);
      setActiveChat(null);
      await refresh();
      notify("Profile blocked");
    } catch (e) {
      fail(e);
    }
  }
  async function report(e, p) {
    e.preventDefault();
    try {
      await api("/report/" + p.id, {
        method: "POST",
        body: Object.fromEntries(new FormData(e.target)),
      });
      setModal(null);
      notify("Report recorded.");
    } catch (e) {
      fail(e);
    }
  }
  const cards = (list) =>
    list.length ? (
      <div className="people-grid">
        {list.map((p) => (
          <MatchCard
            key={p.id}
            person={p}
            onSave={save}
            onDetail={(p) => setModal({ kind: "profile", p })}
            onConnect={connect}
          />
        ))}
      </div>
    ) : (
      <Empty
        title="No matching profiles"
        text="Try adjusting your preferences or check back as new people join."
        action={
          <Button
            variant="outline"
            onClick={() => {
              setArea("All areas");
              setFilter("All profiles");
              setQuery("");
              setMaxRent("Any budget");
            }}
          >
            Clear filters
          </Button>
        }
      />
    );
  if (loading)
    return (
      <div className="loading">
        <div className="brand">
          <div className="brand-mark">
            <House size={25} />
            <span />
          </div>
          roomsync<span>.</span>
        </div>
        <LoaderCircle className="spin" size={30} />
        <p>Getting your home ready...</p>
      </div>
    );
  if (!me && publicConfig.demoEnabled)
    return <main className="auth-form"><h1>RoomSync demo</h1><p>Explore fictional profiles in a separate workspace. Use fictional information only.</p><Button onClick={startDemo}>Try demo</Button>{initError}</main>;
  if(me && publicConfig.requireEmail && !me.emailVerified)
    return <main className="auth-form"><h1>Check your inbox</h1><p>Verify your email before using RoomSync. Your link expires in 24 hours.</p>
      <Button onClick={()=>location.reload()}>I verified my email</Button>
      <Button variant="outline" onClick={async()=>{try{setInitError((await api("/auth/resend",{method:"POST",body:{}})).message)}catch(e){setInitError(e.message)}}}>Resend link</Button>
      <Button variant="outline" onClick={signOut}>Sign out</Button><p role="status">{initError}</p></main>;
  if (!me)
    return (
      <Auth
        onDone={handleLogin}
        onDemo={startDemo}
        error={initError}
        initialRegister={authRegister}
        config={publicConfig} resetToken={resetToken} onClearReset={()=>setResetToken("")}
      />
    );
  return (
    <div className="app-shell">
      {rtc.overlay}
      {showNav && (
        <div className="nav-backdrop" onClick={() => setShowNav(false)} />
      )}
      <aside className={"sidebar " + (showNav ? "open" : "")}>
        <div
          className="brand"
          onClick={() => navigate("home")}
          role="button"
          tabIndex={0}
          onKeyDown={(e) => e.key === "Enter" && navigate("home")}
        >
          <div className="brand-mark">
            <House size={22} />
            <span />
          </div>
          roomsync<span>.</span>
        </div>
        <div className="side-caption">WORKSPACE</div>
        <nav>
          {(me.role==="ADMIN"?[["admin","Admin panel",ShieldCheck],...nav]:nav).map(([k, label, Icon]) => (
            <button
              className={"nav-item " + (page === k ? "current" : "")}
              key={k}
              onClick={() => navigate(k)}
            >
              <Icon size={19} />
              <span>{label}</span>
              {((k==="visits"&&visitAlert)||(k==="messages"&&rtc.missed.length>0))&&<span className="nav-dot"/>}
              {k === "saved" && saved.length > 0 && (
                <span className="nav-count">{saved.length}</span>
              )}
              {k === "messages" &&
                connections.filter(
                  (c) =>
                    c.unread>0 || c.status === "PENDING" &&
                    Number(c.receiver) === Number(me.id),
                ).length > 0 && <span className="nav-dot" />}
            </button>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <div className="safe-card">
            <div className="safe-icon">
              <ShieldCheck size={20} />
            </div>
            <h4>Move in with confidence.</h4>
            <p>
              Take your time. Meet publicly, verify the room, and agree on the
              basics.
            </p>
            <button
              onClick={() => setModal({ kind: "safety" })}
              className="link-btn"
            >
              Safety checklist <ArrowUpRight size={14} />
            </button>
          </div>
          <button
            className={"nav-item " + (page === "profile" ? "current" : "")}
            onClick={() => navigate("profile")}
          >
            <Settings size={19} /> Profile & settings
          </button>
          <div className="sidebar-account">
            <Avatar person={me} />
            <div>
              <strong>{me.name}</strong>
              <small>
                {me.guest ? "Demo workspace" : "Personal workspace"}
              </small>
            </div>
            <button
              className="icon-btn"
              aria-label="Sign out"
              title="Sign out"
              onClick={signOut}
            >
              <LogOut size={18} />
            </button>
          </div>
        </div>
      </aside>
      <main className="main">
        <header className="topbar">
          <div className="top-left">
            <button
              className="icon-btn mobile-menu"
              onClick={() => setShowNav(true)}
              aria-label="Open menu"
            >
              <Menu size={24} />
            </button>
            <span className="breadcrumb">
              My workspace <ChevronRight size={15} />{" "}
              <b>
                {
                  ((page==="admin"?["admin","Admin panel"]:nav.find((x) => x[0] === page)) || [
                    "",
                    "Profile & settings",
                  ])[1]
                }
              </b>
            </span>
          </div>
          <div className="top-actions">
            <button
              className="top-search"
              onClick={() => {
                navigate("discover");
                setTimeout(
                  () => document.querySelector("#search-profiles")?.focus(),
                  150,
                );
              }}
            >
              <Search size={17} />
              <span>Search flatmates</span>
            </button>
            <button
              className="icon-btn notification"
              onClick={() => setModal({ kind: "notifications" })}
              title="Notifications"
              aria-label="Notifications"
            >
              <Bell size={20} />
              {connections.some(
                (c) =>
                  c.unread>0 || c.status === "PENDING" &&
                  Number(c.receiver) === Number(me.id),
              ) && <i />}
            </button>
            <button className="top-profile" onClick={() => navigate("profile")}>
              <Avatar person={me} size="small" />
              <ChevronDown size={15} />
            </button>
          </div>
        </header>
        <div className="page-content" key={page}>
          {me.guest && (
            <div className="demo-strip">
              <span>
                <Info size={14} /> Demo workspace · fictional profiles and
                sample listings
              </span>
              <Button onClick={signOut}>Exit demo</Button>
            </div>
          )}
          {me.role!=="ADMIN"&&!me.guest&&!me.profileComplete&&<div className="onboarding-note"><div><Info size={17}/> Complete your profile to appear in search and send connection requests.</div><Button onClick={()=>navigate("profile")}>Complete profile</Button></div>}
          {publicConfig.requireEmail&&!me.emailVerified&&!me.guest&&<div className="onboarding-note"><div><ShieldCheck size={17}/> Verify your email before connecting or listing.</div><div><Button variant="outline" onClick={async()=>{try{notify((await api("/auth/resend",{method:"POST",body:{}})).message)}catch(e){fail(e)}}}>Resend link</Button><Button variant="outline" onClick={async()=>{try{setMe((await api("/me")).profile)}catch(e){fail(e)}}}>Refresh</Button></div></div>}
          {page==="profile"&&me.profileComplete&&!me.guest&&me.role==="USER"&&<section className="panel">
            <h3>Profile content review</h3><p>Moderators review your public profile. This does not verify identity. Editing resets the review.</p>
            {["NONE","REJECTED"].includes(me.profileReview)?<Button onClick={async()=>{try{
              await api("/profile/review",{method:"POST",body:{}});setMe((await api("/me")).profile)
            }catch(e){fail(e)}}}>Request review</Button>:<b>{me.profileReview}</b>}
          </section>}
          {page==="admin"&&me.role==="ADMIN"&&<AdminPanel api={api} notify={notify}/>}
          {page==="billing"&&<BillingPage api={api} notify={notify} me={me} onRefresh={refresh}/>}
          {page === "home" && (
            <>
              <div className="welcome">
                <div>
                  <div className="eyebrow">
                    <MapPin size={15} />
                    {me.area}, {me.city}
                  </div>
                  <h1>
                    Hey, {me.name.split(" ")[0]}{" "}
                    <span className="wave">👋</span>
                  </h1>
                  <p>Find your kind of people, and your kind of home.</p>
                </div>
                <Button variant="outline" onClick={() => navigate("profile")}>
                  <Pencil size={16} /> Edit profile
                </Button>
              </div>
              <section className="hero">
                <div className="hero-copy">
                  <div className="hero-kicker">
                    <Sparkles size={15} /> Built around how you live
                  </div>
                  <h2>
                    Better flatmates.
                    <br />
                    Better mornings.
                  </h2>
                  <p>
                    Find people who respect your space, match your budget and
                    actually wash their dishes.
                  </p>
                  <Button variant="cream" onClick={() => navigate("discover")}>
                    Find my flatmate <ArrowRight size={19} />
                  </Button>
                </div>
                <div className="hero-photo">
                  <img
                    src="/images/living.jpg"
                    alt="Cozy modern apartment with a bright living area"
                  />
                  <div className="hero-overlay" />
                  <div className="hero-float">
                    <span className="float-icon">
                      <UsersRound size={21} />
                    </span>
                    <div>
                      <strong>
                        {eligible.length} compatible{" "}
                        {eligible.length === 1 ? "person" : "people"}
                      </strong>
                      <small>Based on your preferences</small>
                    </div>
                  </div>
                </div>
              </section>
              <div className="summary-grid">
                <button onClick={() => navigate("discover")}>
                  <span className="summary-icon green">
                    <UsersRound size={22} />
                  </span>
                  <div>
                    <b>{eligible.length}</b>
                    <span>Compatible matches</span>
                  </div>
                  <ChevronRight size={17} />
                </button>
                <button onClick={() => navigate("saved")}>
                  <span className="summary-icon sand">
                    <Bookmark size={21} />
                  </span>
                  <div>
                    <b>{saved.length}</b>
                    <span>Saved profiles</span>
                  </div>
                  <ChevronRight size={17} />
                </button>
                <button onClick={() => navigate("rooms")}>
                  <span className="summary-icon blue">
                    <House size={22} />
                  </span>
                  <div>
                    <b>{rooms.filter((r) => r.active).length}</b>
                    <span>Rooms available</span>
                  </div>
                  <ChevronRight size={17} />
                </button>
              </div>
              <div className="section-head">
                <div>
                  <h2>Recommended for you</h2>
                  <p>People aligned with your budget and lifestyle.</p>
                </div>
                <button
                  className="link-btn"
                  onClick={() => navigate("discover")}
                >
                  See all matches <ArrowRight size={16} />
                </button>
              </div>
              {cards(eligible.slice(0, 3))}
              <div className="section-head">
                <div>
                  <h2>Explore available rooms</h2>
                  <p>Find a space to call home.</p>
                </div>
                <button className="link-btn" onClick={() => navigate("rooms")}>
                  View rooms <ArrowRight size={16} />
                </button>
              </div>
              <div className="room-grid">
                {rooms
                  .filter((r) => r.active)
                  .slice(0, 3)
                  .map((r) => (
                    <RoomCard
                      key={r.id}
                      room={r}
                      me={me}
                      onDetail={(r) => setModal({ kind: "room", r })}

                    />
                  ))}
              </div>
            </>
          )}
          {page === "discover" && (
            <>
              <div className="page-heading">
                <div>
                  <div className="eyebrow">
                    <Sparkles size={15} /> Your people
                  </div>
                  <h1>Find flatmates</h1>
                  <p>
                    Explore compatible people, understand the differences, then
                    connect.
                  </p>
                </div>
                <Button variant="outline" onClick={() => navigate("profile")}>
                  <SlidersHorizontal size={17} /> My preferences
                </Button>
              </div>
              <div className="filter-panel">
                <div className="search-field">
                  <Search size={18} />
                  <input
                    id="search-profiles"
                    placeholder="Search name, occupation or area"
                    value={query}
                    onChange={(e) => setQuery(e.target.value)}
                  />
                </div>
                <Select
                  label="Area"
                  value={area}
                  onChange={setArea}
                  items={discoveryAreas}
                />
                <select
                  aria-label="Maximum budget"
                  value={maxRent}
                  onChange={(e) => setMaxRent(e.target.value)}
                >
                  <option>Any budget</option>
                  {[15000, 18000, 20000, 25000, 30000].map((x) => (
                    <option key={x} value={x}>
                      Up to {money(x)}
                    </option>
                  ))}
                </select>
                <Select
                  label="Compatibility filter"
                  value={filter}
                  onChange={setFilter}
                  items={["Scored only", "All profiles"]}
                />
              </div>
              <div className="results-row">
                <span>
                  <b>{filtered.length}</b> profiles found
                </span>
                <span>{searching?"Searching…":"Weighted by shared answers"}</span>
              </div>
              {searching?<div aria-label="Searching profiles" role="status" className="match-loading"><div/><div/><div/></div>:cards(filtered)}
              <div className="info-note">
                <Info size={18} /> Match scores reflect self-reported preference
                alignment, not a guarantee of compatibility or safety.
              </div>
            </>
          )}
          {page === "saved" && (
            <>
              <div className="page-heading">
                <div>
                  <div className="eyebrow">
                    <Bookmark size={15} /> Your shortlist
                  </div>
                  <h1>Saved profiles</h1>
                  <p>Keep the people you want to get to know better.</p>
                </div>
                <Button onClick={() => navigate("discover")}>
                  Discover flatmates <ArrowRight size={17} />
                </Button>
              </div>
              {saved.length ? (
                cards(saved)
              ) : (
                <Empty
                  icon={Bookmark}
                  title="Your shortlist is empty"
                  text="Save profiles you like using the bookmark icon."
                  action={
                    <Button onClick={() => navigate("discover")}>
                      Explore profiles
                    </Button>
                  }
                />
              )}
            </>
          )}
          {page === "rooms" && (
            <>
              <div className="page-heading">
                <div>
                  <div className="eyebrow">
                    <Building2 size={15} /> Shared spaces
                  </div>
                  <h1>Find a room</h1>
                  <p>
                    Explore shared homes, or find someone to fill your spare
                    room.
                  </p>
                </div>
                <Button onClick={() => setModal({ kind: "newRoom" })}>
                  <Plus size={19} /> Post vacancy
                </Button>
              </div>
              <div className="vac-tabs">
                <button aria-pressed={showMap&&!mine} onClick={()=>{setMine(false);setShowMap(mine||!showMap);setOffset(0)}}>{showMap&&!mine?"Hide map":"Explore map"}</button>
                <button aria-pressed={!mine} onClick={()=>setMine(false)}>Find rooms</button>
                <button aria-pressed={mine} onClick={()=>setMine(true)}>My listings</button>
              </div>
              <div className="vac-filters">
                <label>Monthly rent up to<input type="number" min="0" value={rentCap} placeholder="Any rent" onChange={e=>setRentCap(e.target.value)}/></label>
                <label>Facility<select value={facility} onChange={e=>setFacility(e.target.value)}>
                  <option value="">All facilities</option>{facilities.map(x=><option key={x}>{x}</option>)}</select></label>
                <label>Listed by<select value={sourceFilter} onChange={e=>setSourceFilter(e.target.value)}>
                  <option value="">Anyone</option><option value="TENANT">Existing tenant</option><option value="OWNER">Property owner</option></select></label>
                <button className="link-btn" onClick={()=>{setRentCap("");setFacility("");setSourceFilter("");setRoomQuery("");setRoomArea("All areas")}}>Clear filters</button>
              </div>
              <div className="filter-panel">
                <div className="search-field">
                  <Search size={18} />
                  <input
                    placeholder="Search rooms or areas"
                    value={roomQuery}
                    onChange={(e) => setRoomQuery(e.target.value)}
                  />
                </div>
                <Select
                  label="Area"
                  value={roomArea}
                  onChange={setRoomArea}
                  items={listingAreas}
                />
              </div>
              <div className="results-row">
                <span>
                  <b>{shownRooms.length}</b> listings
                </span>
                <span>Visit in person before paying.</span>
              </div>
              {showMap&&!mine&&<DiscoveryMap point={centre} setPoint={setCentre} radius={radius} setRadius={setRadius} rooms={shownRooms} onOpen={r=>setModal({kind:"room",r})}/>}
              {offset>0&&<Button variant="outline" onClick={()=>setOffset(offset-250)}>Previous page</Button>}
              {results.length===250&&<Button variant="outline" onClick={()=>setOffset(offset+250)}>Next page</Button>}
              {roomLoading?<p role="status">Finding rooms…</p>:roomError?<p role="alert">{roomError}</p>:shownRooms.length ? (
                <div className="room-grid">
                  {shownRooms.map((r) => (
                    <RoomCard
                      key={r.id}
                      room={r}
                      me={me}
                      onDetail={(r) => setModal({ kind: "room", r })}

                    />
                  ))}
                </div>
              ) : (
                <Empty
                  icon={House}
                  title="No rooms found"
                  text="Try another area, or create a listing for your available space."
                />
              )}
            </>
          )}
          {page==="visits"&&(enabled?<Visits me={me} api={api} items={visits} load={loadVisits} rtc={rtc} notify={notify}/>:<p>Visits require a regular member account.</p>)}
          {page==="groups"&&(me.guest?<p>Group creation requires a regular account.</p>:<Groups api={api} me={me} connections={connections}/>)}
          {page === "messages" && (
            <>
              <div className="page-heading">
                <div>
                  <div className="eyebrow">
                    <MessageCircle size={15} /> Connections
                  </div>
                  <h1>Messages</h1>
                  <p>
                    Start with a conversation. Take the time to get to know each
                    other.
                  </p>
                </div>
              </div>
              {rtc.missed.map(m=><div key={m.id} className="missed">Missed {m.video?"video":"voice"} call from {connections.find(c=>c.id===m.connectionId)?.person.name||"a connection"} · {new Date(m.missedAt).toLocaleString()} <button className="link-btn" onClick={()=>rtc.dismiss(m.id).catch(fail)}>Dismiss</button></div>)}
              <div
                className={"chat-layout " + (activeChat ? "chat-selected" : "")}
              >
                <div className="chat-list">
                  <div className="chat-list-title">
                    <h3>Inbox</h3>
                    <span>{connections.length}</span>
                  </div>
                  <label className="field"><input type="search" aria-label="Search conversations" placeholder="Name or latest message" value={inboxQuery} onChange={e=>setInboxQuery(e.target.value)}/></label>
                  {connections.length ? (
                    connections.filter(c=>(c.person.name+" "+c.lastMessage).toLowerCase().includes(inboxQuery.toLowerCase())).map((c) => (
                      <button
                        className={
                          "chat-person " + (activeChat === c.id ? "active" : "")
                        }
                        key={c.id}
                        onClick={() => setActiveChat(c.id)}
                      >
                        <Avatar person={c.person} />
                        <div>
                          <strong>{c.person.name}</strong>{c.unread>0&&<b> {c.unread} unread</b>}
                          <small>
                            {c.status === "PENDING"
                              ? "Connection pending"
                              : c.lastMessage}
                          </small>
                        </div>
                        {c.status === "PENDING" && (
                          <span className="pending-dot" />
                        )}
                      </button>
                    ))
                  ) : (
                    <div className="muted chat-empty-text">
                      No connections yet.
                    </div>
                  )}
                </div>
                <div className="chat-main">
                  {chat ? (
                    <>
                      <div className="chat-header">
                        <button
                          className="icon-btn back-chat"
                          onClick={() => setActiveChat(null)}
                          aria-label="Back to inbox"
                        >
                          <ArrowLeft size={20} />
                        </button>
                        <Avatar person={chat.person} />
                        <div>
                          <b>{chat.person.name}</b>
                          <small>
                            {chat.person.sample
                              ? "Sample profile"
                              : chat.status.toLowerCase()}
                          </small>
                        </div>
                        <button
                          className="icon-btn"
                          aria-label="Safety tips"
                          onClick={() => setModal({ kind: "safety" })}
                        >
                          <ShieldCheck size={21} />
                        </button>
                      </div>
                      {["PENDING","ACCEPTED"].includes(chat.status)&&<button className="btn outline" onClick={async()=>{
                        try{
                          const fit=await api("/connections/"+activeChat+"/fit");
                          if(conversationRef.current===activeChat)setModal({kind:"fit",fit});
                        }catch(e){fail(e)}
                      }}>Review compatibility</button>}
                      {chat.status === "ACCEPTED" ? (
                        <>
                          {enabled&&rtc.controls(activeChat)}
                          <div className="chat-messages">
                            <div className="chat-safety">
                              <ShieldCheck size={15} /> Keep personal details
                              private until you feel comfortable.
                            </div>
                            {older && messages.length>0 && <Button variant="outline" onClick={async()=>{
                              try{const batch=await api("/messages/"+activeChat+"?before="+messages[0].id);
                                if(conversationRef.current===activeChat){mergeMessages(batch);setOlder(batch.length===50)}}catch(e){fail(e)}
                            }}>Load earlier messages</Button>}
                            {messages.length === 0 && (
                              <div className="chat-empty-text muted">
                                Say hello and ask about the important stuff.
                              </div>
                            )}
                            {messages.map((m) => (
                              <div
                                className={
                                  "message " +
                                  (Number(m.sender) === Number(me.id)
                                    ? "mine"
                                    : "theirs")
                                }
                                key={m.id}
                              >
                                {m.body}
                                <small>
                                  {m.sender===me.id?(m.readAt?"Read / ":"Sent / "):""}
                                  {new Date(m.sentAt).toLocaleTimeString(
                                    "en-IN",
                                    { hour: "numeric", minute: "2-digit" },
                                  )}
                                </small>
                              </div>
                            ))}
                          </div>
                          <form className="chat-compose" onSubmit={send}>
                            <input
                              aria-label="Message"
                              placeholder="Write a message..."
                              value={chatText}
                              onChange={(e) => setChatText(e.target.value)}
                              maxLength={2000}
                            />
                            <Button
                              disabled={busy || !chatText.trim()}
                              aria-label="Send message"
                            >
                              <Send size={19} />
                            </Button>
                          </form>
                        </>
                      ) : (
                        <Empty
                          icon={Clock}
                          title={
                            chat.status === "PENDING"
                              ? "Connection pending"
                              : "Connection declined"
                          }
                          text={
                            Number(chat.receiver) === Number(me.id) &&
                            chat.status === "PENDING"
                              ? "Accept this request to start chatting."
                              : "You can chat when both people agree."
                          }
                          action={
                            Number(chat.receiver) === Number(me.id) &&
                            chat.status === "PENDING" ? (
                              <div className="row">
                                <Button
                                  variant="outline"
                                  onClick={() => respond(false)}
                                >
                                  Decline
                                </Button>
                                <Button onClick={() => respond(true)}>
                                  Accept
                                </Button>
                              </div>
                            ) : null
                          }
                        />
                      )}
                    </>
                  ) : (
                    <Empty
                      icon={MessageCircle}
                      title="Select a conversation"
                      text="Your messages appear here once you connect."
                      action={
                        <Button
                          variant="outline"
                          onClick={() => navigate("discover")}
                        >
                          Find people
                        </Button>
                      }
                    />
                  )}
                </div>
              </div>
            </>
          )}
          {page === "agreements" && (
            <>
              <div className="page-heading">
                <div>
                  <div className="eyebrow">
                    <ClipboardList size={15} /> Live together better
                  </div>
                  <h1>House agreements</h1>
                  <p>Write down expectations before the keys change hands.</p>
                </div>
                <Button onClick={() => setModal({ kind: "agreement" })}>
                  <Plus size={19} /> New agreement
                </Button>
              </div>
              <div className="agreement-banner">
                <span className="summary-icon green">
                  <ClipboardList size={29} />
                </span>
                <div>
                  <h3>Start the hard conversations early.</h3>
                  <p>
                    Use a draft to discuss bills, quiet hours, chores, guests,
                    and exit expectations. This is not a legal rental agreement.
                  </p>
                </div>
              </div>
              {agreements.length ? (
                <div className="agreement-grid">
                  {agreements.map((a) => (
                    <article className="panel agreement" key={a.id}>
                      <FileText size={28} />
                      <h3>{a.title}</h3>
                      <p>
                        {a.rules.slice(0, 180)}
                        {a.rules.length > 180 ? "…" : ""}
                      </p>
                      <div className="row">
                        <Button
                          variant="outline"
                          onClick={() => setModal({ kind: "agreement", a })}
                        >
                          <Pencil size={15} /> Edit
                        </Button>
                        <Button
                          variant="ghost"
                          onClick={() => deleteAgreement(a)}
                        >
                          <Trash2 size={16} />
                        </Button>
                      </div>
                    </article>
                  ))}
                </div>
              ) : (
                <Empty
                  icon={ClipboardList}
                  title="No agreements yet"
                  text="Create your first household expectations draft."
                  action={
                    <Button onClick={() => setModal({ kind: "agreement" })}>
                      <Plus size={15} /> Create a draft
                    </Button>
                  }
                />
              )}
            </>
          )}
          {page === "profile" && (
            <>
              <div className="page-heading">
                <div>
                  <div className="eyebrow">
                    <UserRound size={15} /> About you
                  </div>
                  <h1>My profile</h1>
                  <p>
                    Keep your preferences up to date so your matches stay
                    relevant.
                  </p>
                </div>
                <Button variant="outline" onClick={signOut}>
                  <LogOut size={17} /> {me.guest ? "Exit demo" : "Sign out"}
                </Button>
              </div>
              <ProfileEditor me={me} onSave={updateProfile} />
              <div className="settings-actions"><a href="/legal.html#privacy" className="link-btn" target="_blank" rel="noreferrer">Privacy notice</a>{publicConfig.contactEmail&&<a className="link-btn" href={"mailto:"+publicConfig.contactEmail}>Contact support</a>}{!me.guest&&me.role!=="ADMIN"&&<Button variant="outline" className="danger-text" onClick={()=>setModal({kind:"deactivate"})}>Deactivate account</Button>}{!me.guest&&me.role==="USER"&&<Button variant="outline" className="danger-text" onClick={()=>setModal({kind:"erase"})}>Delete account permanently</Button>}</div>
            </>
          )}
          <footer>
            RoomSync <span>·</span> Compatibility, not certainty.{" "}
            <button onClick={() => setModal({ kind: "safety" })}>Safety checklist</button><a className="link-btn" href="/legal.html" target="_blank" rel="noreferrer">Terms & privacy</a>
          </footer>
        </div>
      </main>
      {modal && (
        <Modal
          title={
            modal.kind==="erase"?"Permanent account deletion":modal.kind==="fit"?"Compatibility details":modal.kind==="deactivate"?"Deactivate account":modal.kind === "profile"
              ? "Flatmate profile"
              : modal.kind === "room"
                ? "Room details"
                : modal.kind === "newRoom"
                  ? (modal.r?"Edit vacancy":"Post vacancy")
                  : modal.kind === "agreement"
                    ? "Household agreement draft"
                    : modal.kind === "report"
                      ? "Report profile"
                      : modal.kind === "notifications"
                        ? "Notifications"
                        : "Safety checklist"
          }
          onClose={() => setModal(null)}
          wide={["profile", "newRoom", "agreement"].includes(modal.kind)}
        >
          {modal.kind==="erase"&&<form className="modal-form" onSubmit={async e=>{
            e.preventDefault();
            const form=e.currentTarget;
            const submit=form.querySelector('button[type="submit"]');
            submit.disabled=true;
            try{
              await api("/auth/delete",{method:"POST",body:Object.fromEntries(new FormData(form))});
              window.location.replace("/");
            }catch(err){form.elements.password.value="";submit.disabled=false;fail(err)}
          }}>
            <p>This permanently removes your profile, listings, photos, saved matches, visits, private conversations for both participants and your group messages. A remaining member takes over shared groups. All sessions end.</p>
            <p>Resolve subscriptions first. Private storage cleanup and backup expiry may take longer. This cannot be undone.</p>
            <Field label="Current password"><input required name="password" type="password" autoComplete="current-password"/></Field>
            <Field label="Type DELETE MY ACCOUNT"><input name="confirm" required pattern="DELETE MY ACCOUNT" autoComplete="off"/></Field>
            <div className="modal-actions"><Button type="button" variant="outline" onClick={()=>setModal(null)}>Keep account</Button>
              <Button type="submit" className="erase-submit">Permanently delete my data</Button></div>
          </form>}
          {modal.kind==="deactivate"&&<form className="modal-form" onSubmit={async e=>{e.preventDefault();try{await api("/auth/deactivate",{method:"POST",body:Object.fromEntries(new FormData(e.target))});setModal(null);setMe(null);setResults([]);setMine(false);setMessages([]);setActiveChat(null);csrf="";setPeople([]);setRooms([]);setConnections([])}catch(err){fail(err)}}}><p>Your profile will no longer appear in search, your listings will be unlisted, and you will be signed out. Some records are retained for security and billing. Cancel paid subscriptions first.</p><Field label="Password"><input name="password" type="password" required/></Field><Field label="Type DEACTIVATE to confirm"><input name="confirm" required pattern="DEACTIVATE"/></Field><div className="modal-actions"><Button type="button" variant="outline" onClick={()=>setModal(null)}>Cancel</Button><Button>Deactivate</Button></div></form>}
          {modal.kind === "profile" &&
            (() => {
              let p = people.find((x) => x.id === modal.p.id) || modal.p;
              return (
                <div className="detail">
                  <div className="detail-top">
                    <Avatar person={p} size="xl" />
                    <div>
                      <h2>
                        {p.name}, {p.age}
                      </h2>
                      <p>
                        {p.occupation} · {p.area}, {p.city}
                      </p>
                      {p.sample && (
                        <span className="sample-label">
                          Fictional sample profile
                        </span>
                      )}
                    </div>
                    <Score match={p.match} />
                  </div>
                  <p className="detail-bio">{p.bio || "No bio yet."}</p>
                  <div className="detail-meta">
                    <div>
                      <Wallet size={18} />
                      <span>
                        Budget
                        <br />
                        <b>
                          {money(p.minBudget)} – {money(p.maxBudget)}
                        </b>
                      </span>
                    </div>
                    <div>
                      <CalendarDays size={18} />
                      <span>
                        Move-in
                        <br />
                        <b>{dateLabel(p.moveIn)}</b>
                      </span>
                    </div>
                    <div>
                      <House size={18} />
                      <span>
                        Looking for
                        <br />
                        <b>{(p.intentions||p.looking).split(",").map(k=>intentions[k]).join(" · ")}</b>
                      </span>
                    </div>
                  </div>
                  {rooms.filter(r=>r.ownerId===p.id&&r.active).map(r=><Button key={r.id} variant="outline" onClick={()=>setModal({kind:"room",r})}>View vacancy · {r.title}</Button>)}
                  <h3>Compatibility breakdown</h3>
                  <p className="muted small">
                    Weighted preference alignment, not a prediction of
                    relationship success.
                  </p>
                  <div className="factor-list">
                    {p.match.factors.map((f) => (
                      <div className="factor" key={f.label}>
                        <div>
                          <b>{f.label}</b>
                          <small>{f.detail} / weight {f.weight}</small>
                        </div>
                        <div className="factor-meter">
                          <span
                            style={{
                              width: f.score + "%",
                              background: f.score < 60 ? "#d99b3a" : undefined,
                            }}
                          />
                        </div>
                        <b>{f.score}%</b>
                      </div>
                    ))}
                  </div>
                  {p.match.conflicts.length > 0 && (
                    <div className="info-note warning">
                      <AlertTriangle size={18} />
                      {p.match.conflicts.join(" · ")}
                    </div>
                  )}
                  <div className="modal-actions">
                    <Button variant="outline" onClick={() => save(p)}>
                      <Bookmark
                        size={16}
                        fill={p.saved ? "currentColor" : "none"}
                      />
                      {p.saved ? "Saved" : "Save"}
                    </Button>
                    <Button onClick={() => connect(p)}>
                      Connect <ArrowRight size={17} />
                    </Button>
                  </div>
                  <div className="detail-tools">
                    <button onClick={() => setModal({ kind: "report", p })}>
                      <Flag size={15} /> Report
                    </button>
                    <button onClick={() => block(p)}>
                      <Shield size={15} /> Block
                    </button>
                  </div>
                </div>
              );
            })()}
          {modal.kind === "room" && (
            <div className="detail">
              <Gallery room={modal.r}/>
              <h2>{modal.r.title}</h2>
              <p className="muted">
                {modal.r.area}, {modal.r.city} · {modal.r.type}
              </p>
              <p>{modal.r.description}</p>
              <div className="detail-meta">
                <div>
                  <Wallet size={18} />
                  <span>
                    Rent / month
                    <br />
                    <b>{money(modal.r.rent)}</b>
                  </span>
                </div>
                <div>
                  <Shield size={18} />
                  <span>
                    Deposit
                    <br />
                    <b>{money(modal.r.deposit)}</b>
                  </span>
                </div>
                <div>
                  <CalendarDays size={18} />
                  <span>
                    Available
                    <br />
                    <b>{dateLabel(modal.r.available)}</b>
                  </span>
                </div>
              </div>
              <div className="info-note">
                <Info size={17} />{" "}
                {modal.r.sample
                  ? "Fictional sample listing. "
                  : modal.r.image.startsWith("/api/")?"Member-submitted image. ":"Illustrative image. "}
                Property and identity not verified. Inspect before paying.
              </div>
              <RoomFacts room={modal.r}/>
              {enabled&&modal.r.ownerId!==me.id&&<VisitRequest room={modal.r} api={api}
                connection={connections.find(c=>c.person.id===modal.r.ownerId&&c.status==="ACCEPTED")}
                done={()=>{setModal(null);navigate("visits");notify("Visit requested")}}/>}
              {modal.r.ownerId===me.id&&<p>Detail opens by other members (including repeat visits): {modal.r.detailOpens}</p>}
              {modal.r.ownerId===me.id&&<div className="vac-actions">
                <Button disabled={busy} onClick={()=>setModal({kind:"newRoom",r:modal.r})}>Edit</Button>
                <Button disabled={busy} variant="outline" onClick={()=>changeVacancy(modal.r,modal.r.active?"PAUSED":"OPEN")}>{modal.r.active?"Pause":"Reopen"}</Button>
                {modal.r.vacancyState!=="FILLED"&&<Button disabled={busy} variant="outline" onClick={()=>changeVacancy(modal.r,"FILLED")}>Mark filled</Button>}
                <Button disabled={busy} variant="outline" onClick={()=>changeVacancy(modal.r,"DELETED")}>Delete</Button>
              </div>}
              <p>Listed by <b>{modal.r.ownerName}</b></p>{Number(modal.r.ownerId)===Number(me.id)&&<p className="info-note">Review: {modal.r.reviewState}{modal.r.reviewNote?" · "+modal.r.reviewNote:""}</p>}
              {Number(modal.r.ownerId) !== Number(me.id) && (
                <Button
                  onClick={() =>
                    connect({ id: modal.r.ownerId, name: modal.r.ownerName })
                  }
                >
                  Contact flatmate <MessageCircle size={17} />
                </Button>
              )}
            </div>
          )}
          {modal.kind === "newRoom" && (
            <VacancyForm room={modal.r} api={api} options={options} done={async()=>{
              setModal(null);setMine(true);setRoomQuery("");setRoomArea("All areas");setFacility("");setRentCap("");setSourceFilter("");setOffset(0);
              await refresh();notify(me.guest?"Demo vacancy saved":"Saved for moderator review");
            }}/>
          )}
          {modal.kind === "agreement" && (
            <form
              className="modal-form"
              onSubmit={(e) => submitAgreement(e, modal.a)}
            >
              <Field label="Draft title">
                <input
                  name="title"
                  required
                  defaultValue={modal.a?.title || "Our shared home"}
                  maxLength={150}
                />
              </Field>
              <Field label="Household expectations">
                <textarea
                  rows={12}
                  name="rules"
                  required
                  maxLength={10000}
                  defaultValue={modal.a?.rules || defaultRules}
                />
              </Field>
              <div className="info-note">
                <Info size={17} /> A discussion draft for flatmates, not legal
                advice, a lease, or a signed contract.
              </div>
              <div className="modal-actions">
                <Button
                  variant="outline"
                  type="button"
                  onClick={() => setModal(null)}
                >
                  Cancel
                </Button>
                <Button disabled={busy}>
                  <Check size={17} /> Save draft
                </Button>
              </div>
            </form>
          )}
          {modal.kind === "report" && (
            <form className="modal-form" onSubmit={(e) => report(e, modal.p)}>
              <p>
                Report <b>{modal.p.name}</b> for suspicious or inappropriate
                behaviour.
              </p>
              <Field label="Reason">
                <textarea
                  name="reason"
                  required
                  maxLength={500}
                  rows={4}
                  placeholder="Explain your concern."
                />
              </Field>
              <div className="modal-actions">
                <Button
                  variant="outline"
                  type="button"
                  onClick={() => setModal(null)}
                >
                  Cancel
                </Button>
                <Button>Submit report</Button>
              </div>
            </form>
          )}
          {modal.kind === "notifications" && (
            <div className="detail">
              {connections.filter(
                (c) =>
                  c.unread>0 || c.status === "PENDING" &&
                  Number(c.receiver) === Number(me.id),
              ).length ? (
                <>
                  <h3>Requests and unread messages</h3>
                  {connections
                    .filter(
                      (c) =>
                        c.unread>0 || c.status === "PENDING" &&
                        Number(c.receiver) === Number(me.id),
                    )
                    .map((c) => (
                      <button
                        className="chat-person"
                        key={c.id}
                        onClick={() => {
                          setModal(null);
                          setActiveChat(c.id);
                          navigate("messages");
                        }}
                      >
                        <Avatar person={c.person} />
                        <div>
                          <strong>{c.person.name}</strong>{c.unread>0&&<b> {c.unread} unread</b>}
                          <small>{c.unread?"Open conversation":"Requested to connect"}</small>
                        </div>
                        <ChevronRight size={17} />
                      </button>
                    ))}
                </>
              ) : (
                <Empty
                  icon={Bell}
                  title="You're all caught up"
                  text="Connection requests will appear here."
                />
              )}
            </div>
          )}
          {modal.kind==="fit"&&<div className="detail">
            <h3>{modal.fit.scorable?modal.fit.score+"% match":"More profile details needed"}</h3>
            {modal.fit.conflicts.map(x=><p key={x}>{x}</p>)}
            {modal.fit.factors.map(x=><p key={x.label}><strong>{x.label} · {x.score}%</strong> {x.detail}</p>)}
            <button className="btn" onClick={()=>setModal(null)}>Back to enquiry</button>
          </div>}
          {modal.kind === "safety" && (
            <div className="detail">
              <div className="safety-list">
                {[
                  [
                    "Chat first",
                    "Discuss budgets, guest habits, sleep schedules and house expectations.",
                  ],
                  [
                    "Verify independently",
                    "Check identity and the landlord’s authority in a safe way; RoomSync does not verify IDs in this MVP.",
                  ],
                  [
                    "Meet in public",
                    "Choose a public place and tell someone you trust before meeting.",
                  ],
                  [
                    "Visit the property",
                    "Do not transfer rent or deposits for an unseen property. Check the agreement and deposit terms.",
                  ],
                  [
                    "Respect privacy",
                    "Do not share sensitive documents in chat, and use block or report if you feel uncomfortable.",
                  ],
                ].map(([t, d]) => (
                  <div key={t}>
                    <CheckCircle2 size={20} />
                    <div>
                      <b>{t}</b>
                      <p>{d}</p>
                    </div>
                  </div>
                ))}
              </div>
              <Button onClick={() => setModal(null)}>
                Got it <Check size={17} />
              </Button>
            </div>
          )}
        </Modal>
      )}
      {toast && (
        <div className={"toast " + toast.type} role="status">
          {toast.type === "error" ? (
            <AlertTriangle size={19} />
          ) : (
            <CheckCircle2 size={19} />
          )}
          <span>{toast.text}</span>
          <button
            className="icon-btn"
            onClick={() => setToast(null)}
            aria-label="Dismiss notification"
          >
            <X size={17} />
          </button>
        </div>
      )}
    </div>
  );
}
createRoot(document.getElementById("root")).render(<App />);
