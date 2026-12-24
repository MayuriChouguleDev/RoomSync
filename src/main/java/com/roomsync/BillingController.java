package com.roomsync;
import java.time.*;import java.sql.Timestamp;import java.util.*;
import jakarta.servlet.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.databind.*;

@RestController @RequestMapping("/api/billing")
public class BillingController{
 private final DbAccess a;private final BillingService b;private final CloudSettings config;private final ObjectMapper json;
 public BillingController(DbAccess a,BillingService b,CloudSettings c,ObjectMapper j){this.a=a;this.b=b;config=c;json=j;}
 private boolean guest(long uid){return Boolean.TRUE.equals(a.first("SELECT guest FROM accounts WHERE id=?",uid).get("guest"));}
 private String mode(long uid){return guest(uid)?"demo":b.provider();}
 private List<Map<String,Object>> history(long uid){return a.rows("SELECT id,plan_code,provider,status,amount_paise,period_end,created_at,checkout_url FROM subscriptions WHERE user_id=? AND provider=? ORDER BY id DESC FETCH FIRST 25 ROWS ONLY",uid,mode(uid));}
 @GetMapping("/plans")public List<Map<String,Object>> plans(){return b.plans();}
 @GetMapping("/status")public Map<String,Object> status(HttpSession s){long uid=a.id(s);return Map.of("plan",b.activePlan(uid),"roomLimit",b.roomLimit(uid),"mode",guest(uid)?"demo":config.billingReady()?config.billingMode:"disabled","history",history(uid));}
 @PostMapping("/checkout")@Transactional public Map<String,Object> checkout(@RequestBody Map<String,Object> m,HttpServletRequest r){
    a.csrf(r);long uid=a.id(r.getSession());a.verified(uid);
    String plan=DbAccess.required(m,"plan",12).toUpperCase(Locale.ROOT);if(!Set.of("PLUS","PRO").contains(plan))throw DbAccess.error(HttpStatus.BAD_REQUEST,"Choose Plus or Pro");
    if(!Boolean.TRUE.equals(m.get("acceptTerms")))throw DbAccess.error(HttpStatus.BAD_REQUEST,"Confirm monthly billing and cancellation terms");
    if(guest(uid))throw DbAccess.error(HttpStatus.BAD_REQUEST,"Use the clearly labelled demo subscription option");
    if(!config.billingReady())throw DbAccess.error(HttpStatus.SERVICE_UNAVAILABLE,"Checkout has not been configured");
    a.db.queryForObject("SELECT id FROM accounts WHERE id=? FOR UPDATE",Long.class,uid);
    if(!b.activePlan(uid).equals("FREE"))throw DbAccess.error(HttpStatus.CONFLICT,"Cancel the existing subscription before starting another.");
    var pending=a.rows("SELECT * FROM subscriptions WHERE user_id=? AND provider=? AND status='PENDING' ORDER BY id DESC FETCH FIRST 1 ROW ONLY",uid,b.provider());
    if(!pending.isEmpty()){var p=pending.getFirst();b.updateFromProvider(p,b.providerCall("GET","/subscriptions/"+p.get("providerSubscriptionId"),null));var now=a.first("SELECT * FROM subscriptions WHERE id=?",p.get("id"));
      if("PENDING".equals(now.get("status"))){if(!plan.equals(now.get("planCode")))throw DbAccess.error(HttpStatus.CONFLICT,"Cancel the pending checkout before choosing a different plan.");return Map.of("checkoutUrl",b.safeLink((String)now.get("checkoutUrl")),"mode",config.billingMode);}
      if(!b.activePlan(uid).equals("FREE"))throw DbAccess.error(HttpStatus.CONFLICT,"You already have an active subscription.");
    }
    String pid=b.planId(plan);b.validatePlan(plan,b.providerCall("GET","/plans/"+pid,null));
    JsonNode remote=b.providerCall("POST","/subscriptions",Map.of("plan_id",pid,"total_count",12,"quantity",1,"customer_notify",0,"notes",Map.of("roomsync_account",String.valueOf(uid),"plan",plan)));
    String sid=remote.path("id").asText();if(!sid.matches("sub_[A-Za-z0-9]+"))throw DbAccess.error(HttpStatus.BAD_GATEWAY,"Invalid provider subscription");
    String url=b.safeLink(remote.path("short_url").asText());
    a.db.update("INSERT INTO subscriptions(user_id,plan_code,provider_subscription_id,provider,status,amount_paise,checkout_url) VALUES(?,?,?,?,?,?,?)",uid,plan,sid,b.provider(),"PENDING",BillingService.PRICE.get(plan),url);
    return Map.of("checkoutUrl",url,"mode",config.billingMode);
 }
 @PostMapping("/demo")@Transactional public Map<String,Object> demo(@RequestBody Map<String,Object> m,HttpServletRequest r){a.csrf(r);long uid=a.id(r.getSession());if(!config.demo||!guest(uid))throw DbAccess.error(HttpStatus.FORBIDDEN,"Demo subscriptions are only for sample workspaces");String plan=DbAccess.required(m,"plan",12);if(!Set.of("PLUS","PRO").contains(plan))throw DbAccess.error(HttpStatus.BAD_REQUEST,"Invalid plan");a.db.update("UPDATE subscriptions SET status='CANCELLED' WHERE user_id=? AND provider='demo'",uid);a.db.update("INSERT INTO subscriptions(user_id,plan_code,provider,status,amount_paise,period_end) VALUES(?,?,'demo','ACTIVE',0,?)",uid,plan,Timestamp.from(Instant.now().plus(Duration.ofDays(30))));return status(r.getSession());}
 @PostMapping("/refresh")@Transactional public Map<String,Object> refresh(HttpServletRequest r){a.csrf(r);long uid=a.id(r.getSession());if(config.billingReady()&&!guest(uid)){for(var p:a.rows("SELECT * FROM subscriptions WHERE user_id=? AND provider=? AND status IN ('PENDING','ACTIVE','CANCEL_AT_END','HALTED') ORDER BY id DESC FETCH FIRST 5 ROWS ONLY",uid,b.provider()))b.updateFromProvider(p,b.providerCall("GET","/subscriptions/"+p.get("providerSubscriptionId"),null));}return status(r.getSession());}
 @PostMapping("/cancel/{id}")@Transactional public Map<String,Object> cancel(@PathVariable long id,HttpServletRequest r){a.csrf(r);long uid=a.id(r.getSession());var p=a.first("SELECT * FROM subscriptions WHERE id=? AND user_id=? AND provider=? FOR UPDATE",id,uid,mode(uid));if(guest(uid)){a.db.update("UPDATE subscriptions SET status='CANCELLED' WHERE id=?",id);return status(r.getSession());}if(!Set.of("ACTIVE","PENDING","HALTED").contains(p.get("status")))throw DbAccess.error(HttpStatus.CONFLICT,"This subscription cannot be cancelled here.");boolean atEnd="ACTIVE".equals(p.get("status"));var remote=b.providerCall("POST","/subscriptions/"+p.get("providerSubscriptionId")+"/cancel",Map.of("cancel_at_cycle_end",atEnd?1:0));b.updateFromProvider(p,remote);if(atEnd&&"active".equals(remote.path("status").asText()))a.db.update("UPDATE subscriptions SET status='CANCEL_AT_END' WHERE id=?",id);return status(r.getSession());}
 @PostMapping("/confirm/{id}") @Transactional
 public Map<String,Object> confirm(@PathVariable long id,@RequestBody Map<String,Object> data,HttpServletRequest request){
    a.csrf(request);
    long uid=a.id(request.getSession());
    if(!config.billingReady()||guest(uid))throw DbAccess.error(HttpStatus.FORBIDDEN,"Checkout disabled");
    var row=a.first("SELECT provider_subscription_id FROM subscriptions WHERE id=? AND user_id=? AND provider=? FOR UPDATE",id,uid,b.provider());
    String payment=DbAccess.required(data,"razorpay_payment_id",100);
    String signature=DbAccess.required(data,"razorpay_signature",128);
    if(!payment.matches("pay_[A-Za-z0-9]+")||!BillingService.verifySignature(payment+"|"+row.get("providerSubscriptionId"),signature,config.billingSecret))
      throw DbAccess.error(HttpStatus.FORBIDDEN,"Invalid checkout response");
    var previous=a.rows("SELECT subscription_id FROM payment_receipts WHERE payment_id=?",payment);
    if(previous.isEmpty())a.db.update("INSERT INTO payment_receipts(payment_id,subscription_id) VALUES(?,?)",payment,id);
    else if(!previous.getFirst().get("subscriptionId").equals(id))throw DbAccess.error(HttpStatus.CONFLICT,"Receipt already bound");
    return a.first("SELECT payment_id,verified_at FROM payment_receipts WHERE payment_id=?",payment);
 }

 @GetMapping("/receipts")
 public List<Map<String,Object>> receipts(HttpSession session){
    return a.rows("SELECT p.payment_id,p.verified_at,s.plan_code FROM payment_receipts p JOIN subscriptions s ON p.subscription_id=s.id WHERE s.user_id=? AND s.provider=? ORDER BY p.verified_at DESC LIMIT 100",a.id(session),b.provider());
 }

 @PostMapping("/webhook")@Transactional public Map<String,Object> webhook(@RequestBody String raw,@RequestHeader(value="X-Razorpay-Signature",required=false)String signature,@RequestHeader(value="X-Razorpay-Event-Id",required=false)String eventId)throws Exception{
    if(raw.length()>500000||!config.billingReady()||!BillingService.verifySignature(raw,signature,config.webhookSecret))throw DbAccess.error(HttpStatus.FORBIDDEN,"Invalid webhook signature");
    JsonNode event=json.readTree(raw);String type=event.path("event").asText(),sid=event.path("payload").path("subscription").path("entity").path("id").asText();
    if(!type.startsWith("subscription.")||!sid.matches("sub_[A-Za-z0-9]+"))return Map.of("ok",true);
    var list=a.rows("SELECT * FROM subscriptions WHERE provider_subscription_id=? AND provider=? FOR UPDATE",sid,b.provider());if(list.isEmpty())return Map.of("ok",true);
    if(eventId==null||eventId.isBlank()||eventId.length()>150)eventId=UUID.nameUUIDFromBytes(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    if(a.db.queryForObject("SELECT COUNT(*) FROM billing_events WHERE event_id=?",Integer.class,eventId)>0)return Map.of("ok",true);
    b.updateFromProvider(list.getFirst(),b.providerCall("GET","/subscriptions/"+sid,null));
    a.db.update("INSERT INTO billing_events(event_id,provider,event_type) VALUES(?,?,?)",eventId,b.provider(),type.substring(0,Math.min(80,type.length())));
    return Map.of("ok",true);
 }
}
