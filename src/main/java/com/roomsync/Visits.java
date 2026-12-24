package com.roomsync;

import java.util.*;
import jakarta.servlet.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.scheduling.annotation.Scheduled;
import static com.roomsync.DbAccess.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/visits")
public class Visits {
    private final DbAccess a;
    private final InboxSocket inbox;
    Visits(DbAccess access,InboxSocket inbox){this.a=access;this.inbox=inbox;}
    private void notifyAfter(long user){
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
            new org.springframework.transaction.support.TransactionSynchronization(){
                public void afterCommit(){inbox.signal(user);}
            });
    }
    private long future(long time){
        long now=System.currentTimeMillis();
        if(time<=now||time>now+15552000000L)throw error(BAD_REQUEST,"Choose a time within the next 180 days");
        return time;
    }
    @GetMapping
    public List<Map<String,Object>> list(HttpSession session){
        long uid=a.id(session);
        if(a.settings.demo)return List.of();
        return a.rows("""
          SELECT v.id,v.starts,v.proposed_by,v.room_id,v.connection_id,v.guest_id,v.mode,v.state,v.revision,r.title,r.owner_id,
            CASE WHEN v.state='ACCEPTED' AND v.starts>? AND r.active AND r.review_state='APPROVED' THEN v.address END AS address
          FROM visits v JOIN rooms r ON r.id=v.room_id JOIN connections c ON c.id=v.connection_id
          JOIN accounts peer ON peer.id=CASE WHEN v.guest_id=? THEN r.owner_id ELSE v.guest_id END
          WHERE (v.guest_id=? OR r.owner_id=?) AND c.status='ACCEPTED' AND peer.state='ACTIVE'
          AND NOT EXISTS(SELECT 1 FROM blocks b WHERE (b.user_id=? AND b.target_id=peer.id) OR (b.target_id=? AND b.user_id=peer.id))
          ORDER BY v.starts DESC LIMIT 200
          """,System.currentTimeMillis()-3600000,uid,uid,uid,uid,uid);
    }
    record Request(long roomId,long connectionId,long starts,String mode){}
    @PostMapping @Transactional
    public Map<String,Object> create(@RequestBody Request data,HttpServletRequest req){
        a.csrf(req);long uid=a.id(req.getSession()),host=a.peer(uid,data.connectionId);
        a.first("SELECT id FROM rooms WHERE id=? AND owner_id=? AND active AND review_state='APPROVED' FOR UPDATE",data.roomId,host);
        if(!"VIDEO".equals(data.mode)&&!"IN_PERSON".equals(data.mode))throw error(BAD_REQUEST,"Invalid visit mode");
        if(!a.rows("SELECT id FROM visits WHERE guest_id=? AND room_id=? AND starts>? AND state IN ('ACCEPTED','REQUESTED')",
                uid,data.roomId,System.currentTimeMillis()).isEmpty())throw error(CONFLICT,"Update the existing visit");
        long id=a.insert("INSERT INTO visits(room_id,connection_id,guest_id,proposed_by,starts,mode,state) VALUES(?,?,?,?,?,?,'REQUESTED')",
            data.roomId,data.connectionId,uid,uid,future(data.starts),data.mode);
        notifyAfter(host);return Map.of("id",id);
    }
    record Decision(String action,int revision,Long starts,String address){}
    @PutMapping("/{id}") @Transactional
    public void change(@PathVariable long id,@RequestBody Decision data,HttpServletRequest req){
        a.csrf(req);long uid=a.id(req.getSession());
        var v=a.first("""
          SELECT v.*,r.owner_id,r.active,r.review_state FROM visits v JOIN rooms r ON r.id=v.room_id
          WHERE v.id=? AND (v.guest_id=? OR r.owner_id=?) FOR UPDATE
          """,id,uid,uid);
        long peer=a.peer(uid,(long)v.get("connectionId")),time=(long)v.get("starts"),by=(long)v.get("proposedBy");
        boolean host=v.get("ownerId").equals(uid),pending="REQUESTED".equals(v.get("state"));
        if(!pending&&!"ACCEPTED".equals(v.get("state"))||time<=System.currentTimeMillis()||data.action==null)
            throw error(CONFLICT,"Visit is no longer editable");
        String state,address=null;
        if(!"CANCEL".equals(data.action)&&(!Boolean.TRUE.equals(v.get("active"))||!"APPROVED".equals(v.get("reviewState"))))
            throw error(CONFLICT,"Listing unavailable");
        switch(data.action){
            case "RESCHEDULE" -> {time=future(data.starts==null?0:data.starts);by=uid;state="REQUESTED";}
            case "CANCEL" -> state="CANCELLED";
            case "ACCEPT","DECLINE" -> {
                if(!pending||by==uid)throw error(FORBIDDEN,"Only the recipient can respond");
                state=data.action.equals("ACCEPT")?"ACCEPTED":"DECLINED";
                if(state.equals("ACCEPTED")&&!a.rows("SELECT id FROM visits WHERE room_id=? AND state='ACCEPTED' AND starts>? AND starts<?",
                    v.get("roomId"),time-3600000,time+3600000).isEmpty())throw error(CONFLICT,"Choose another one-hour slot");
            }
            case "ADDRESS" -> {
                if(!host||pending||!"IN_PERSON".equals(v.get("mode")))throw error(FORBIDDEN,"Host approval required");
                address=data.address==null?null:data.address.strip();
                if(address!=null&&(address.isEmpty()||address.length()>300))throw error(BAD_REQUEST,"Invalid meeting address");
                state="ACCEPTED";
            }
            default -> throw error(BAD_REQUEST,"Invalid action");
        }
        if(a.db.update("UPDATE visits SET state=?,starts=?,proposed_by=?,address=?,revision=revision+1 WHERE id=? AND revision=?",
                state,time,by,address,id,data.revision)!=1)throw error(CONFLICT,"Visit changed. Refresh and retry.");
        notifyAfter(peer);
    }
    @Scheduled(fixedDelay=60000)
    void cleanup(){
        a.db.update("UPDATE visits SET address=NULL WHERE address IS NOT NULL AND (starts<=? OR room_id IN (SELECT id FROM rooms WHERE NOT active OR review_state<>'APPROVED'))",System.currentTimeMillis()-3600000);
        a.db.update("DELETE FROM missed_calls WHERE missed_at<?",new java.sql.Timestamp(System.currentTimeMillis()-2592000000L));
    }
}
