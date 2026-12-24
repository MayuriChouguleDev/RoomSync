package com.roomsync;

import java.util.*;
import java.time.Instant;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/calls")
public class CallSettings {
    private final DbAccess access;
    @Value("${STUN_URL:}") String stun;
    @Value("${TURN_URL:}") String turn;
    @Value("${TURN_SECRET:}") String secret;
    CallSettings(DbAccess access){this.access=access;}
    @GetMapping("/{cid}/ice")
    public Map<String,Object> ice(@PathVariable long cid,HttpSession session)throws Exception{
        long uid=access.id(session);
        access.peer(uid,cid);
        List<Object> servers=new ArrayList<>();
        if(stun.startsWith("stun:"))servers.add(Map.of("urls",stun));
        if(!turn.isBlank()&&!secret.isBlank()){
            String user=(Instant.now().getEpochSecond()+7500)+":"+UUID.randomUUID();
            Mac mac=Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA1"));
            servers.add(Map.of("urls",turn.split(","),"username",user,"credential",
                Base64.getEncoder().encodeToString(mac.doFinal(user.getBytes(StandardCharsets.UTF_8)))));
        }
        boolean production="production".equals(access.settings.environment);
        if(production&&(turn.isBlank()||secret.isBlank()))throw DbAccess.error(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"Private relay not configured");
        return Map.of("iceServers",servers,"iceTransportPolicy",production?"relay":"all");
    }
    @GetMapping("/missed")
    public List<Map<String,Object>> missed(HttpSession session){
        long uid=access.id(session);
        var calls=access.rows("SELECT id,connection_id,video,missed_at FROM missed_calls WHERE recipient=? ORDER BY id DESC LIMIT 25",uid);
        return calls.stream().filter(c->{
            try{access.peer(uid,(long)c.get("connectionId"));return true;}
            catch(org.springframework.web.server.ResponseStatusException denied){return false;}
        }).toList();
    }
    @DeleteMapping("/missed/{id}")
    public void dismiss(@PathVariable long id,HttpServletRequest req){
        access.csrf(req);access.db.update("DELETE FROM missed_calls WHERE id=? AND recipient=?",id,access.id(req.getSession()));
    }
}
