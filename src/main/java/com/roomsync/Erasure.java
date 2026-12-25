package com.roomsync;

import jakarta.servlet.http.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.springframework.http.HttpStatus.*;
import static com.roomsync.DbAccess.error;

@RestController
public class Erasure {
    private final DbAccess a;
    private final InboxSocket inbox;
    private final PrivateChannel channel;
    private final PhotoObjects objects;
    private final BCryptPasswordEncoder encoder=new BCryptPasswordEncoder();

    Erasure(DbAccess a,InboxSocket inbox,PrivateChannel channel,PhotoObjects objects){
        this.a=a;this.inbox=inbox;this.channel=channel;this.objects=objects;
    }

    @PostMapping("/api/auth/delete") @Transactional
    public void erase(@RequestBody Map<String,Object> body,HttpServletRequest req){
        a.csrf(req);
        var session=req.getSession();
        long uid=a.sessionUser(session);
        var user=a.first("SELECT role,password_hash FROM accounts WHERE id=? FOR UPDATE",uid);
        // Recheck revocation after waiting for any concurrent password change or suspension.
        a.sessionUser(session);
        if(a.settings.demo||!"USER".equals(user.get("role")))throw error(FORBIDDEN,"Personal accounts only");
        if(!body.keySet().equals(Set.of("confirm","password"))||!"DELETE MY ACCOUNT".equals(body.get("confirm"))
            ||!encoder.matches(DbAccess.password(body),(String)user.get("passwordHash")))
            throw error(BAD_REQUEST,"Check your password and confirmation phrase");
        if(!a.rows("""
            SELECT id FROM subscriptions WHERE user_id=? AND provider<>'demo'
            AND (provider<>'razorpay-test' OR status NOT IN ('CANCELLED','EXPIRED')) FOR UPDATE
            """,uid).isEmpty())throw error(CONFLICT,"Resolve outstanding subscriptions in Billing or contact support before deleting.");

        var db=a.db;
        var peers=db.queryForList("SELECT CASE WHEN sender=? THEN receiver ELSE sender END FROM connections WHERE sender=? OR receiver=?",Long.class,uid,uid,uid);
        db.queryForList("SELECT id FROM rooms WHERE owner_id=? FOR UPDATE",uid);
        db.queryForList("SELECT object_key FROM room_photos WHERE room_id IN (SELECT id FROM rooms WHERE owner_id=?) AND object_key IS NOT NULL",String.class,uid).forEach(objects::retire);
        db.update("DELETE FROM moderation_audit WHERE (target_type='ACCOUNT' AND target_id=?) OR (target_type='ROOM' AND target_id IN (SELECT id FROM rooms WHERE owner_id=?)) OR (target_type='REPORT' AND target_id IN (SELECT id FROM reports WHERE reporter=? OR target_id=?))",uid,uid,uid,uid);
        db.update("DELETE FROM reports WHERE reporter=? OR target_id=?",uid,uid);
        db.update("DELETE FROM favorites WHERE user_id=? OR target_id=?",uid,uid);
        db.update("DELETE FROM blocks WHERE user_id=? OR target_id=?",uid,uid);
        db.update("DELETE FROM visits WHERE guest_id=? OR proposed_by=? OR room_id IN (SELECT id FROM rooms WHERE owner_id=?)",uid,uid,uid);
        db.update("DELETE FROM missed_calls WHERE connection_id IN (SELECT id FROM connections WHERE sender=? OR receiver=?)",uid,uid);
        db.update("DELETE FROM messages WHERE connection_id IN (SELECT id FROM connections WHERE sender=? OR receiver=?)",uid,uid);
        db.update("DELETE FROM connections WHERE sender=? OR receiver=?",uid,uid);
        db.update("DELETE FROM room_photos WHERE room_id IN (SELECT id FROM rooms WHERE owner_id=?)",uid);
        db.update("DELETE FROM room_images WHERE room_id IN (SELECT id FROM rooms WHERE owner_id=?)",uid);
        db.update("DELETE FROM rooms WHERE owner_id=?",uid);
        db.update("DELETE FROM agreements WHERE owner_id=?",uid);
        db.update("DELETE FROM payment_receipts WHERE subscription_id IN (SELECT id FROM subscriptions WHERE user_id=?)",uid);
        db.update("DELETE FROM subscriptions WHERE user_id=?",uid);
        db.update("DELETE FROM account_tokens WHERE user_id=?",uid);
        db.update("DELETE FROM household_chat WHERE sender=?",uid);
        db.update("DELETE FROM household_members WHERE member_id=?",uid);
        for(long group:db.queryForList("SELECT id FROM households WHERE leader=? FOR UPDATE",Long.class,uid)){
            var next=db.queryForList("SELECT member_id FROM household_members WHERE household=? AND membership='JOINED' ORDER BY joined_at,member_id LIMIT 1",Long.class,group);
            if(next.isEmpty()){
                db.update("DELETE FROM household_chat WHERE household=?",group);
                db.update("DELETE FROM household_members WHERE household=?",group);
                db.update("DELETE FROM households WHERE id=?",group);
            }else db.update("UPDATE households SET leader=?,title='Shared household',preference='' WHERE id=?",next.getFirst(),group);
        }
        db.update("DELETE FROM profiles WHERE id=?",uid);
        if(db.update("DELETE FROM accounts WHERE id=? AND role='USER'",uid)!=1)throw error(CONFLICT,"Account changed");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            public void afterCommit(){
                try{session.invalidate();}catch(IllegalStateException ignored){}
                channel.revoke(uid);
                inbox.signal(uid);
                peers.forEach(inbox::signal);
            }
        });
    }
}
