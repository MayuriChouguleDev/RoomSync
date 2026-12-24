package com.roomsync;
import java.util.*;
import jakarta.servlet.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
@RestController @RequestMapping("/api/admin")
public class AdminController{
 private final DbAccess a;public AdminController(DbAccess access){a=access;}
 private int count(String sql){return a.db.queryForObject(sql,Integer.class);}
 private void audit(long admin,String action,String type,long id,String note){a.db.update("INSERT INTO moderation_audit(admin_id,action,target_type,target_id,note) VALUES(?,?,?,?,?)",admin,action,type,id,note);}
 @GetMapping("/overview")public Map<String,Object> overview(HttpSession s){a.admin(s);return Map.of(
    "users",count("SELECT COUNT(*) FROM accounts WHERE guest=FALSE AND sample=FALSE AND role='USER'"),
    "activeUsers",count("SELECT COUNT(*) FROM accounts WHERE state='ACTIVE' AND role='USER' AND guest=FALSE AND sample=FALSE"),
    "rooms",count("SELECT COUNT(*) FROM rooms r JOIN accounts a ON a.id=r.owner_id WHERE r.active=TRUE AND a.guest=FALSE AND a.sample=FALSE"),
    "pendingRooms",count("SELECT COUNT(*) FROM rooms WHERE review_state='PENDING' AND active=TRUE"),
    "openReports",count("SELECT COUNT(*) FROM reports r JOIN accounts a ON a.id=r.reporter WHERE r.status='OPEN' AND a.guest=FALSE AND a.sample=FALSE"),
    "activeSubscriptions",count("SELECT COUNT(*) FROM subscriptions WHERE status IN ('ACTIVE','CANCEL_AT_END') AND period_end>CURRENT_TIMESTAMP AND provider='razorpay-live'"),
    "testSubscriptions",count("SELECT COUNT(*) FROM subscriptions WHERE provider='razorpay-test'"),
    "connections",count("SELECT COUNT(*) FROM connections c JOIN accounts a ON a.id=c.sender WHERE status='ACCEPTED' AND a.guest=FALSE AND a.sample=FALSE"));
 }
 @GetMapping("/users")public List<Map<String,Object>> users(HttpSession s,@RequestParam(defaultValue="") String q){a.admin(s);if(q.length()>100)throw DbAccess.error(HttpStatus.BAD_REQUEST,"Search is too long");String query="%"+q.toLowerCase(Locale.ROOT)+"%";return a.rows("SELECT a.id,a.email,a.role,a.state,a.email_verified,a.profile_complete,a.profile_review,a.created_at,p.bio,p.name,p.city,p.area FROM accounts a JOIN profiles p ON a.id=p.id WHERE a.guest=FALSE AND a.sample=FALSE AND (LOWER(a.email) LIKE ? OR LOWER(p.name) LIKE ?) ORDER BY a.id DESC FETCH FIRST 200 ROWS ONLY",query,query);}
 @GetMapping("/rooms")public List<Map<String,Object>> rooms(HttpSession s){a.admin(s);return a.rows("SELECT r.*,EXISTS(SELECT 1 FROM rooms x WHERE x.id<>r.id AND x.active AND x.city=r.city AND x.area=r.area AND x.rent=r.rent AND LOWER(x.title)=LOWER(r.title)) AS possible_duplicate,(SELECT COUNT(*) FROM room_photos img WHERE img.room_id=r.id) AS photo_count,p.name AS owner_name FROM rooms r JOIN profiles p ON p.id=r.owner_id JOIN accounts a ON a.id=p.id WHERE r.vacancy_state<>'DELETED' AND a.guest=FALSE AND a.sample=FALSE ORDER BY CASE WHEN review_state='PENDING' THEN 0 ELSE 1 END,r.id DESC FETCH FIRST 200 ROWS ONLY");}
 @GetMapping("/reports")public List<Map<String,Object>> reports(HttpSession s){a.admin(s);return a.rows("SELECT r.*,p.name AS reporter_name,t.name AS target_name FROM reports r JOIN profiles p ON p.id=r.reporter JOIN profiles t ON t.id=r.target_id JOIN accounts a ON a.id=p.id WHERE a.guest=FALSE AND a.sample=FALSE ORDER BY CASE WHEN r.status='OPEN' THEN 0 ELSE 1 END,r.id DESC FETCH FIRST 200 ROWS ONLY");}
 @GetMapping("/subscriptions")public List<Map<String,Object>> subscriptions(HttpSession s){a.admin(s);return a.rows("SELECT s.id,s.user_id,s.plan_code,s.status,s.provider,s.amount_paise,s.period_end,s.created_at,p.name,a.email FROM subscriptions s JOIN profiles p ON p.id=s.user_id JOIN accounts a ON a.id=s.user_id WHERE a.guest=FALSE AND a.sample=FALSE ORDER BY s.id DESC FETCH FIRST 200 ROWS ONLY");}
 @GetMapping("/audit")public List<Map<String,Object>> audit(HttpSession s){a.admin(s);return a.rows("SELECT t.*,p.name AS admin_name FROM moderation_audit t JOIN profiles p ON p.id=t.admin_id ORDER BY t.id DESC FETCH FIRST 200 ROWS ONLY");}
 @PostMapping("/users/{id}/review") @Transactional
 public void reviewProfile(@PathVariable long id,@RequestBody Map<String,Object> data,HttpServletRequest req){
   a.csrf(req);long admin=a.admin(req.getSession());
   String decision=DbAccess.required(data,"state",12);
   if(!Set.of("APPROVED","REJECTED").contains(decision))throw DbAccess.error(HttpStatus.BAD_REQUEST,"Invalid decision");
   if(a.db.update("UPDATE accounts SET profile_review=? WHERE id=? AND role='USER' AND state='ACTIVE' AND NOT sample AND NOT guest AND profile_review='PENDING'",decision,id)!=1)
     throw DbAccess.error(HttpStatus.CONFLICT,"No pending request");
   audit(admin,"PROFILE_"+decision,"ACCOUNT",id,DbAccess.required(data,"note",500));
 }
 @PostMapping("/users/{id}/state")@Transactional public Map<String,Object> state(@PathVariable long id,@RequestBody Map<String,Object> m,HttpServletRequest r){a.csrf(r);long admin=a.admin(r.getSession());String state=DbAccess.required(m,"state",20);String note=DbAccess.required(m,"note",500);if(!Set.of("ACTIVE","SUSPENDED").contains(state))throw DbAccess.error(HttpStatus.BAD_REQUEST,"Invalid state");if(a.db.update("UPDATE accounts SET state=?,session_epoch=session_epoch+1 WHERE id=? AND role='USER' AND sample=FALSE AND guest=FALSE",state,id)!=1)throw DbAccess.error(HttpStatus.NOT_FOUND,"User cannot be moderated");audit(admin,"USER_"+state,"ACCOUNT",id,note);return Map.of("ok",true);}
 @PostMapping("/rooms/{id}/review")@Transactional public Map<String,Object> review(@PathVariable long id,@RequestBody Map<String,Object> m,HttpServletRequest r){a.csrf(r);long admin=a.admin(r.getSession());String state=DbAccess.required(m,"state",20);String note=DbAccess.required(m,"note",500);if(!Set.of("APPROVED","REJECTED").contains(state))throw DbAccess.error(HttpStatus.BAD_REQUEST,"Invalid review state");if(a.db.update("UPDATE rooms SET review_state=?,review_note=? WHERE id=?",state,note,id)!=1)throw DbAccess.error(HttpStatus.NOT_FOUND,"Listing not found");audit(admin,"ROOM_"+state,"ROOM",id,note);return Map.of("ok",true);}
 @PostMapping("/reports/{id}/resolve")@Transactional public Map<String,Object> resolve(@PathVariable long id,@RequestBody Map<String,Object> m,HttpServletRequest r){a.csrf(r);long admin=a.admin(r.getSession());String state=DbAccess.required(m,"state",20);String note=DbAccess.required(m,"note",500);if(!Set.of("RESOLVED","DISMISSED").contains(state))throw DbAccess.error(HttpStatus.BAD_REQUEST,"Invalid report status");if(a.db.update("UPDATE reports SET status=?,resolution=?,resolved_at=CURRENT_TIMESTAMP WHERE id=? AND status='OPEN'",state,note,id)!=1)throw DbAccess.error(HttpStatus.CONFLICT,"Report not open");audit(admin,"REPORT_"+state,"REPORT",id,note);return Map.of("ok",true);}
}
