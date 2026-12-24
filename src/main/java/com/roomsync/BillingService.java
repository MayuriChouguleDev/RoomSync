package com.roomsync;
import com.fasterxml.jackson.databind.*;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.sql.Timestamp;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.*;

@Service
public class BillingService {
 final DbAccess access;final CloudSettings config;final ObjectMapper json;
 final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
 public BillingService(DbAccess a,CloudSettings c,ObjectMapper j){access=a;config=c;json=j;}
 public static final Map<String,Integer> PRICE=Map.of("FREE",0,"PLUS",19900,"PRO",39900);
 public static final Map<String,Integer> LIMIT=Map.of("FREE",1,"PLUS",3,"PRO",8);
 public String provider(){return "razorpay-"+config.billingMode;}
 public String activePlan(long uid){
   String mode=Boolean.TRUE.equals(access.first("SELECT guest FROM accounts WHERE id=?",uid).get("guest"))?"demo":provider();
   if(!mode.equals("demo")&&!config.billingReady())return "FREE";
   var list=access.rows("SELECT plan_code FROM subscriptions WHERE user_id=? AND provider=? AND status IN ('ACTIVE','CANCEL_AT_END') AND period_end>CURRENT_TIMESTAMP ORDER BY CASE WHEN plan_code='PRO' THEN 0 ELSE 1 END FETCH FIRST 1 ROW ONLY",uid,mode);
   return list.isEmpty()?"FREE":(String)list.getFirst().get("planCode");
 }
 public int roomLimit(long uid){return LIMIT.getOrDefault(activePlan(uid),1);}
 public List<Map<String,Object>> plans(){return List.of(
   Map.of("code","FREE","name","Free","price",0,"roomLimit",1,"description","Core discovery and chat","features",List.of("Weighted matching and explanations","Unlimited browsing & messaging","1 active room listing","Household agreements and safety tools")),
   Map.of("code","PLUS","name","Plus","price",199,"roomLimit",3,"description","For active house hunters","features",List.of("All Free features","3 active room listings","Listing management")),
   Map.of("code","PRO","name","Pro","price",399,"roomLimit",8,"description","For listing multiple rooms","features",List.of("All Plus features","8 active room listings","Clearly marked featured listings")));
 }
 public JsonNode providerCall(String method,String path,Object body){
    if(!config.billingReady())throw DbAccess.error(HttpStatus.SERVICE_UNAVAILABLE,"Payment provider is not configured");
    try {
      var builder=HttpRequest.newBuilder(URI.create("https://api.razorpay.com/v1"+path)).timeout(Duration.ofSeconds(10)).header("Authorization","Basic "+Base64.getEncoder().encodeToString((config.billingKey+":"+config.billingSecret).getBytes(StandardCharsets.UTF_8))).header("Content-Type","application/json");
      var request=builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
      var res=http.send(request,HttpResponse.BodyHandlers.ofString());
      if(res.statusCode()/100!=2)throw DbAccess.error(HttpStatus.BAD_GATEWAY,"Payment service could not complete this request. Try again.");
      return json.readTree(res.body());
    }catch(org.springframework.web.server.ResponseStatusException e){throw e;}catch(Exception e){throw DbAccess.error(HttpStatus.BAD_GATEWAY,"Payment service is temporarily unavailable");}
 }
 public String planId(String plan){return switch(plan){case "PLUS"->config.plusPlan;case "PRO"->config.proPlan;default->throw DbAccess.error(HttpStatus.BAD_REQUEST,"Invalid paid plan");};}
 public void validatePlan(String plan,JsonNode remote){
    if(!remote.path("id").asText().equals(planId(plan))||!remote.path("period").asText().equals("monthly")||remote.path("interval").asInt()!=1||remote.path("item").path("amount").asInt()!=PRICE.get(plan)||!remote.path("item").path("currency").asText().equals("INR"))throw DbAccess.error(HttpStatus.SERVICE_UNAVAILABLE,"Payment provider plan does not match this offer; contact support.");
 }
 public String safeLink(String link){
    try{URI uri=URI.create(link);String host=Objects.toString(uri.getHost(),"").toLowerCase(Locale.ROOT);
      if("https".equals(uri.getScheme())&&(host.equals("rzp.io")||host.endsWith(".rzp.io")||host.equals("razorpay.com")||host.endsWith(".razorpay.com")))return link;
    }catch(Exception ignored){}
    throw DbAccess.error(HttpStatus.BAD_GATEWAY,"Payment checkout link is unavailable");
 }
 public void updateFromProvider(Map<String,Object> local,JsonNode remote){
    String remoteId=remote.path("id").asText(),expected=Objects.toString(local.get("providerSubscriptionId"),"");
    String plan=(String)local.get("planCode");
    if(!remoteId.equals(expected)||!remote.path("plan_id").asText().equals(planId(plan)))throw DbAccess.error(HttpStatus.BAD_GATEWAY,"Payment provider returned an unexpected subscription");
    String state=remote.path("status").asText();
    long end=remote.path("current_end").asLong(0);
    boolean paid=remote.path("paid_count").asInt(0)>0&&end>Instant.now().getEpochSecond();
    String status=switch(state){
        case "active","completed" -> paid ? ("CANCEL_AT_END".equals(local.get("status"))?"CANCEL_AT_END":"ACTIVE") : "PENDING";
        case "cancelled" -> "CANCELLED";
        case "expired" -> "EXPIRED";
        case "halted","paused","failed" -> "HALTED";
        default -> "PENDING";
    };
    if(state.equals("completed")&&!paid)status="EXPIRED";
    Timestamp until=end>0?Timestamp.from(Instant.ofEpochSecond(end)):null;
    access.db.update("UPDATE subscriptions SET status=?,period_end=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",status,until,local.get("id"));
 }
 public static boolean verifySignature(String body,String given,String secret){
    if(secret.isBlank()||given==null)return false;
    try{Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));String h=HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));return MessageDigest.isEqual(h.getBytes(StandardCharsets.UTF_8),given.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));}catch(Exception e){return false;}
 }
}
