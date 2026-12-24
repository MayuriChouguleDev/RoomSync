package com.roomsync;

import jakarta.servlet.http.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.jdbc.support.GeneratedKeyHolder;

@Component
public class DbAccess {
 final JdbcTemplate db;
 final CloudSettings settings;
 public DbAccess(JdbcTemplate db,CloudSettings settings){this.db=db;this.settings=settings;}
 public static ResponseStatusException error(HttpStatus s,String m){return new ResponseStatusException(s,m);}
 public Map<String,Object> row(Map<String,Object> r){
   Map<String,Object> out=new LinkedHashMap<>();
   r.forEach((k,v)->{String[] a=k.toLowerCase(Locale.ROOT).split("_");String key=a[0];for(int i=1;i<a.length;i++)key+=Character.toUpperCase(a[i].charAt(0))+a[i].substring(1);
    if(v instanceof java.sql.Clob cl){try{out.put(key,cl.getSubString(1,(int)cl.length()));}catch(Exception x){throw new IllegalStateException(x);}}else out.put(key,v);});return out;
 }
 public List<Map<String,Object>> rows(String sql,Object...values){return db.queryForList(sql,values).stream().map(this::row).toList();}
 public Map<String,Object> first(String sql,Object...values){return rows(sql,values).stream().findFirst().orElseThrow(()->error(HttpStatus.NOT_FOUND,"Not found"));}
 public long insert(String sql,Object...values){var keys=new GeneratedKeyHolder();db.update(c->{var p=c.prepareStatement(sql,new String[]{"id"});for(int i=0;i<values.length;i++)p.setObject(i+1,values[i]);return p;},keys);return Objects.requireNonNull(keys.getKey()).longValue();}
 public long id(HttpSession s){return sessionUser(s,true);}
 public long sessionUser(HttpSession s){return sessionUser(s,false);}
 private long sessionUser(HttpSession s,boolean requireVerified){
   if(s==null||!(s.getAttribute("uid") instanceof Long uid))
     throw error(HttpStatus.UNAUTHORIZED,"Sign in to continue");
   var accounts=rows("SELECT state,session_epoch,guest,sample,email_verified FROM accounts WHERE id=?",uid);
   var a=accounts.isEmpty()?Map.<String,Object>of():accounts.getFirst();
   if(settings.demo!=Boolean.TRUE.equals(a.get("guest")) || Boolean.TRUE.equals(a.get("sample"))
       || !"ACTIVE".equals(a.get("state")) || !Objects.equals(s.getAttribute("epoch"),a.get("sessionEpoch"))){
     s.invalidate();
     throw error(HttpStatus.UNAUTHORIZED,"Session is no longer valid. Please sign in.");
   }
   if(requireVerified && settings.requireEmail && !settings.demo && !Boolean.TRUE.equals(a.get("emailVerified")))
     throw error(HttpStatus.FORBIDDEN,"Verify your email before using this feature.");
   return uid;
 }
 public void csrf(HttpServletRequest r){String token=Objects.toString(r.getSession().getAttribute("csrf"),"");if(token.isBlank()||!token.equals(r.getHeader("X-CSRF-Token")))throw error(HttpStatus.FORBIDDEN,"Refresh and try again");}
 public long admin(HttpSession s){long uid=id(s);if(!"ADMIN".equals(first("SELECT role FROM accounts WHERE id=?",uid).get("role")))throw error(HttpStatus.FORBIDDEN,"Administrator access required");return uid;}
 public void verified(long uid){if(settings.requireEmail){var a=first("SELECT email_verified,guest FROM accounts WHERE id=?",uid);if(!Boolean.TRUE.equals(a.get("emailVerified"))&&!Boolean.TRUE.equals(a.get("guest")))throw error(HttpStatus.FORBIDDEN,"Verify your email before using this feature.");}}
 public static String required(Map<String,Object> m,String key,int max){String x=Objects.toString(m.get(key),"").strip();if(x.isBlank()||x.length()>max)throw error(HttpStatus.BAD_REQUEST,"Invalid "+key);return x;}
 public static String optional(Map<String,Object> m,String key,int max){String x=Objects.toString(m.get(key),"").strip();if(x.length()>max)throw error(HttpStatus.BAD_REQUEST,"Invalid "+key);return x;}
 public static String password(Map<String,Object> m){String p=Objects.toString(m.get("password"),"");if(p.length()<8||p.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)throw error(HttpStatus.BAD_REQUEST,"Password must have at least 8 characters and at most 72 UTF-8 bytes");return p;}
 static final String ELIGIBLE_PEERS="""
     JOIN accounts x ON x.id=c.sender JOIN accounts y ON y.id=c.receiver
     WHERE c.status='ACCEPTED' AND (c.sender=? OR c.receiver=?)
       AND x.state='ACTIVE' AND y.state='ACTIVE' AND x.role='USER' AND y.role='USER'
       AND NOT x.guest AND NOT y.guest AND NOT x.sample AND NOT y.sample
       AND ((x.email_verified AND y.email_verified) OR ?=FALSE)
       AND NOT EXISTS (SELECT 1 FROM blocks b WHERE (b.user_id=c.sender AND b.target_id=c.receiver)
         OR (b.user_id=c.receiver AND b.target_id=c.sender))
     """;
 public long peer(long uid,long cid){
   if(settings.demo)throw error(HttpStatus.FORBIDDEN,"Connection unavailable");
   var c=first("SELECT c.sender,c.receiver FROM connections c "+ELIGIBLE_PEERS+" AND c.id=?",uid,uid,settings.requireEmail,cid);
   return (long)c.get("sender")==uid?(long)c.get("receiver"):(long)c.get("sender");
 }
 public boolean activePeer(long target){return db.queryForObject("SELECT COUNT(*) FROM accounts WHERE id=? AND state='ACTIVE' AND role='USER' AND sample=? AND guest=FALSE AND (email_verified=TRUE OR ?=FALSE)",Integer.class,target,settings.demo,settings.requireEmail)>0;}
}
