package com.roomsync;
import jakarta.servlet.http.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
@RestController @RequestMapping("/api/auth")
public class AccountController {
 private final DbAccess access;private final EmailService email;private final CloudSettings config;
 private final BCryptPasswordEncoder encoder=new BCryptPasswordEncoder(10);
 public AccountController(DbAccess a,EmailService e,CloudSettings c){access=a;email=e;config=c;}
 @PostMapping("/verify") @Transactional public Map<String,Object> verify(@RequestBody Map<String,Object> m){long uid=email.consume(DbAccess.required(m,"token",150),"VERIFY");access.db.update("UPDATE accounts SET email_verified=TRUE WHERE id=?",uid);return Map.of("message","Email verified. You can now sign in.");}
 @PostMapping("/resend") @Transactional public Map<String,Object> resend(HttpServletRequest r){access.csrf(r);long uid=access.sessionUser(r.getSession());if(!config.mailReady())throw DbAccess.error(HttpStatus.SERVICE_UNAVAILABLE,"Email service is not configured");var a=access.first("SELECT email,email_verified,guest FROM accounts WHERE id=?",uid);if(!Boolean.TRUE.equals(a.get("emailVerified"))&&!Boolean.TRUE.equals(a.get("guest")))email.issue(uid,(String)a.get("email"),"VERIFY");return Map.of("message","Check your email for the verification link.");}
 @PostMapping("/forgot") @Transactional public Map<String,Object> forgot(@RequestBody Map<String,Object> m){if(!config.mailReady())throw DbAccess.error(HttpStatus.SERVICE_UNAVAILABLE,"Password reset is not configured");String address=DbAccess.required(m,"email",180).toLowerCase(Locale.ROOT);var list=access.rows("SELECT id,email FROM accounts WHERE email=? AND state='ACTIVE' AND guest=FALSE AND sample=FALSE",address);if(!list.isEmpty())email.issue(((Number)list.getFirst().get("id")).longValue(),address,"RESET");return Map.of("message","If that account exists, a reset link has been sent.");}
 @PostMapping("/reset") @Transactional public Map<String,Object> reset(@RequestBody Map<String,Object> m){String password=DbAccess.password(m);long uid=email.consume(DbAccess.required(m,"token",150),"RESET");access.db.update("UPDATE accounts SET password_hash=?,session_epoch=session_epoch+1 WHERE id=?",encoder.encode(password),uid);return Map.of("message","Password updated. Please sign in again.");}
 @PostMapping("/deactivate") @Transactional public Map<String,Object> deactivate(@RequestBody Map<String,Object> m,HttpServletRequest r){
  access.csrf(r);long uid=access.id(r.getSession());var account=access.first("SELECT role,guest,password_hash FROM accounts WHERE id=?",uid);
  if(!"USER".equals(account.get("role"))||Boolean.TRUE.equals(account.get("guest")))throw DbAccess.error(HttpStatus.FORBIDDEN,"This account cannot be deactivated here");
  if(!"DEACTIVATE".equals(m.get("confirm"))||!encoder.matches(DbAccess.password(m),(String)account.get("passwordHash")))throw DbAccess.error(HttpStatus.BAD_REQUEST,"Password or confirmation is incorrect");
  if(access.db.queryForObject("SELECT COUNT(*) FROM subscriptions WHERE user_id=? AND provider LIKE 'razorpay-%' AND status IN ('PENDING','ACTIVE','CANCEL_AT_END','HALTED') AND (period_end IS NULL OR period_end>CURRENT_TIMESTAMP)",Integer.class,uid)>0)throw DbAccess.error(HttpStatus.CONFLICT,"Cancel all subscriptions and wait for any active period to finish first.");
  access.db.update("UPDATE accounts SET state='DEACTIVATED',session_epoch=session_epoch+1 WHERE id=?",uid);
  access.db.update("UPDATE rooms SET active=FALSE WHERE owner_id=?",uid);
  r.getSession().invalidate();return Map.of("ok",true);
 }
}
