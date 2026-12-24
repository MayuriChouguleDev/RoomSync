package com.roomsync;

import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.sql.Timestamp;
import java.util.*;
import org.slf4j.LoggerFactory;

@Component
public class EmailService{
 private final DbAccess access;private final CloudSettings config;private final ObjectMapper json;
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
 public EmailService(DbAccess a,CloudSettings config,ObjectMapper json){this.access=a;this.config=config;this.json=json;}
 private static String hash(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
 public void issue(long uid,String email,String purpose){
   if(!config.mailReady())return;
   access.db.queryForObject("SELECT id FROM accounts WHERE id=? FOR UPDATE",Long.class,uid);
   if(access.db.queryForObject("SELECT COUNT(*) FROM account_tokens WHERE user_id=? AND purpose=? AND issued_at>?",Integer.class,
       uid,purpose,Timestamp.from(Instant.now().minusSeconds(60)))>0)return;
   byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
   access.db.update("UPDATE account_tokens SET used=TRUE WHERE user_id=? AND purpose=?",uid,purpose);
   access.db.update("INSERT INTO account_tokens(token_hash,user_id,purpose,expires_at) VALUES(?,?,?,?)",hash(token),uid,purpose,Timestamp.from(Instant.now().plus(Duration.ofMinutes(purpose.equals("VERIFY")?1440:30))));
   String link=config.publicUrl.replaceAll("/$","")+"/?"+(purpose.equals("VERIFY")?"verify":"reset")+"="+token;
   String subject=purpose.equals("VERIFY")?"Verify your RoomSync email":"Reset your RoomSync password";
   try{
      if(config.mailbox){
        var dir=java.nio.file.Files.createDirectories(java.nio.file.Path.of("data","dev-mail"));
        java.nio.file.Files.writeString(dir.resolve(UUID.randomUUID()+".txt"),email+System.lineSeparator()+link,
            java.nio.file.StandardOpenOption.CREATE_NEW);
        return;
      }
      var req=HttpRequest.newBuilder(URI.create("https://api.resend.com/emails")).timeout(Duration.ofSeconds(8)).header("Authorization","Bearer "+config.mailKey).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("from",config.mailSender,"to",List.of(email),"subject",subject,"text",subject+"\n\n"+link+"\n\nIf you did not request this, ignore this email.")))).build();
      var result=http.send(req,HttpResponse.BodyHandlers.discarding());
      if(result.statusCode()/100!=2)throw new java.io.IOException();
   }catch(Exception e){LoggerFactory.getLogger(EmailService.class).warn("Transactional email could not be delivered");
      if("VERIFY".equals(purpose))throw DbAccess.error(HttpStatus.SERVICE_UNAVAILABLE,"Verification email unavailable. Try again later.");}
 }
 public long consume(String token,String purpose){
   if(token.length()>150||token.isBlank())throw DbAccess.error(HttpStatus.BAD_REQUEST,"Invalid or expired link");
   String h=hash(token);var rows=access.rows("SELECT user_id FROM account_tokens WHERE token_hash=? AND purpose=? AND used=FALSE AND expires_at > CURRENT_TIMESTAMP",h,purpose);
   if(rows.isEmpty()||access.db.update("UPDATE account_tokens SET used=TRUE WHERE token_hash=? AND used=FALSE",h)!=1)throw DbAccess.error(HttpStatus.BAD_REQUEST,"Invalid or expired link");
   return ((Number)rows.getFirst().get("userId")).longValue();
 }
}
