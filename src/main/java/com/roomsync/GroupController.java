package com.roomsync;

import jakarta.servlet.http.*;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import static org.springframework.http.HttpStatus.*;
import static com.roomsync.DbAccess.*;

@RestController
@RequestMapping("/api/groups")
public class GroupController {
    private final DbAccess access;
    public GroupController(DbAccess access){this.access=access;}

    private long writer(HttpServletRequest request){
        access.csrf(request);
        return access.id(request.getSession());
    }
    private Map<String,Object> lock(long id){
        return access.first("SELECT * FROM households WHERE id=? AND NOT closed FOR UPDATE",id);
    }
    private void leader(Map<String,Object> group,long uid){
        if(!group.get("leader").equals(uid))throw error(FORBIDDEN,"Group administrator required");
    }
    private List<Map<String,Object>> members(long id){
        return access.rows("""
            SELECT p.* FROM household_members m JOIN profiles p ON m.member_id=p.id
            WHERE household=? AND membership='JOINED' ORDER BY joined_at,p.id
            """,id);
    }
    private boolean blocked(long id,long uid){
        return access.db.queryForObject("""
            SELECT COUNT(*) FROM blocks b JOIN household_members m
              ON (b.user_id=m.member_id AND b.target_id=?) OR (b.target_id=m.member_id AND b.user_id=?)
            WHERE m.household=? AND membership='JOINED'
            """,Integer.class,uid,uid,id)>0;
    }
    private void checkJoin(Map<String,Object> group,long uid){
        long id=(long)group.get("id"),admin=(long)group.get("leader");
        var joined=members(id);
        if(joined.size()>=(int)group.get("capacity"))throw error(CONFLICT,"Group full");
        if(!access.activePeer(uid)||!access.activePeer(admin)||blocked(id,uid)||
            access.rows("SELECT id FROM connections WHERE status='ACCEPTED' AND ((sender=? AND receiver=?) OR (sender=? AND receiver=?))",admin,uid,uid,admin).isEmpty())
            throw error(FORBIDDEN,"An accepted connection with the group administrator is required");
        var candidate=access.first("SELECT p.* FROM profiles p JOIN accounts a ON a.id=p.id WHERE p.id=? AND a.profile_complete",uid);
        for(var peer:joined)if(!MatchEngine.compare(peer,candidate).eligible())
            throw error(CONFLICT,"A household requirement is unmet");
    }

    @PostMapping @Transactional
    public Map<String,Object> create(@RequestBody Map<String,Object> data,HttpServletRequest request){
        long uid=writer(request);
        access.first("SELECT id FROM accounts WHERE id=? AND profile_complete AND role='USER' AND NOT guest",uid);
        int capacity;
        try{capacity=Integer.parseInt(required(data,"capacity",2));}
        catch(NumberFormatException e){throw error(BAD_REQUEST,"Invalid capacity");}
        if(capacity<2||capacity>8)throw error(BAD_REQUEST,"Choose 2 to 8 people");
        long id=access.insert("INSERT INTO households(leader,title,preference,capacity) VALUES(?,?,?,?)",
            uid,required(data,"title",80),required(data,"preference",240),capacity);
        access.db.update("INSERT INTO household_members(household,member_id,membership) VALUES(?,?,'JOINED')",id,uid);
        return Map.of("id",id);
    }

    @GetMapping
    public List<Map<String,Object>> list(HttpSession session){
        long uid=access.id(session);
        var groups=access.rows("""
            SELECT h.*,m.membership FROM households h JOIN household_members m ON h.id=m.household
            WHERE m.member_id=? AND NOT h.closed ORDER BY h.id DESC
            """,uid);
        for(var group:groups){
            long id=(long)group.get("id");
            if(blocked(id,uid)){
                group.put("title","Restricted group"); group.remove("preference");
                group.put("restricted",true);continue;
            }
            if(!"JOINED".equals(group.get("membership")))continue;
            var people=members(id);
            int min=0,max=0,total=0,count=0,conflicts=0;
            for(int i=0;i<people.size();i++){
                var person=people.get(i);
                min+=(int)person.get("minBudget");max+=(int)person.get("maxBudget");
                for(int k=0;k<i;k++){
                    var match=MatchEngine.compare(person,people.get(k));
                    if(!match.eligible())conflicts++;
                    if(match.scorable()){total+=match.score();count++;}
                }
            }
            for(var person:people)person.keySet().retainAll(Set.of("id","name","minBudget","maxBudget"));
            group.put("members",people);group.put("minimum",min);group.put("maximum",max);
            group.put("pairs",count);group.put("conflicts",conflicts);
            if(count>0&&conflicts==0)group.put("score",Math.round((double)total/count));
            if(group.get("leader").equals(uid))group.put("pending",access.rows(
                "SELECT member_id FROM household_members WHERE household=? AND membership='INVITED'",id));
        }
        return groups;
    }

    @PostMapping("/{id}/invite/{target}") @Transactional
    public void invite(@PathVariable long id,@PathVariable long target,HttpServletRequest request){
        long uid=writer(request);
        var group=lock(id);leader(group,uid);
        if(!access.rows("SELECT member_id FROM household_members WHERE household=? AND member_id=?",id,target).isEmpty())
            throw error(CONFLICT,"Already invited or joined");
        checkJoin(group,target);
        access.db.update("INSERT INTO household_members(household,member_id,membership) VALUES(?,?,'INVITED')",id,target);
    }

    @PostMapping("/{id}/accept") @Transactional
    public void accept(@PathVariable long id,HttpServletRequest request){
        long uid=writer(request);
        var group=lock(id);
        access.first("SELECT member_id FROM household_members WHERE household=? AND member_id=? AND membership='INVITED'",id,uid);
        checkJoin(group,uid);
        access.db.update("UPDATE household_members SET membership='JOINED',joined_at=CURRENT_TIMESTAMP WHERE household=? AND member_id=?",id,uid);
    }

    @DeleteMapping("/{id}/members/{target}") @Transactional
    public void remove(@PathVariable long id,@PathVariable long target,HttpServletRequest request){
        long uid=writer(request);
        var group=lock(id);
        if(uid!=target)leader(group,uid);
        if(access.db.update("DELETE FROM household_members WHERE household=? AND member_id=?",id,target)!=1)
            throw error(NOT_FOUND,"Membership unavailable");
        if(group.get("leader").equals(target)){
            var next=members(id);
            access.db.update("DELETE FROM household_members WHERE household=? AND membership='INVITED'",id);
            if(next.isEmpty())access.db.update("UPDATE households SET closed=TRUE WHERE id=?",id);
            else access.db.update("UPDATE households SET leader=? WHERE id=?",next.getFirst().get("id"),id);
        }
    }

    private void participant(long id,long uid){
        access.first("SELECT member_id FROM household_members WHERE household=? AND member_id=? AND membership='JOINED'",id,uid);
        if(blocked(id,uid))throw error(FORBIDDEN,"Group restricted by blocking");
    }
    @PostMapping("/{id}/chat") @Transactional
    public Map<String,Object> send(@PathVariable long id,@RequestBody Map<String,Object> data,HttpServletRequest request){
        long uid=writer(request);lock(id);participant(id,uid);
        return Map.of("id",access.insert("INSERT INTO household_chat(household,sender,body) VALUES(?,?,?)",id,uid,required(data,"body",2000)));
    }
    @GetMapping("/{id}/chat")
    public List<Map<String,Object>> history(@PathVariable long id,HttpSession session,@RequestParam(required=false) Long before){
        long uid=access.id(session);participant(id,uid);
        return access.rows("""
            SELECT c.id,p.name,c.body,c.sent_at FROM household_chat c
            JOIN household_members m ON m.household=c.household AND m.member_id=? AND membership='JOINED'
            JOIN profiles p ON p.id=c.sender
            WHERE c.household=? AND c.sent_at>=m.joined_at AND c.id<? ORDER BY c.id DESC LIMIT 50
            """,uid,id,before==null?Long.MAX_VALUE:before).reversed();
    }
}
