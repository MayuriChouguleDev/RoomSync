package com.roomsync;

import tools.jackson.databind.*;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.time.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/** Single-node relay. Only state and deadlines are retained, never coordinates, SDP or ICE. */
@Component
public class PrivateChannel extends TextWebSocketHandler {
    private final DbAccess access;
    private final ObjectMapper json;
    private final Map<Long,WebSocketSession> online=new HashMap<>();
    private final Map<String,Link> links=new HashMap<>();
    private final Map<String,Long> nextRing=new HashMap<>();
    Clock clock=Clock.systemUTC();
    private static final class Link {
        long from,to,cid,until;
        String id;
        boolean location,accepted,video,once;
        Link(long from,long to,long cid,long until,String id){
            this.from=from;this.to=to;this.cid=cid;this.until=until;this.id=id;
        }
    }
    public PrivateChannel(DbAccess access,ObjectMapper json){this.access=access;this.json=json;}
    private long uid(WebSocketSession s){
        return access.id((HttpSession)s.getAttributes().get("session"));
    }
    private boolean valid(long user){
        try{
            var socket=online.get(user);
            return socket!=null&&socket.isOpen()&&uid(socket)==user;
        }catch(Exception ex){return false;}
    }
    private void emit(WebSocketSession socket,Object payload){
        if(socket==null)return;
        try{socket.sendMessage(new TextMessage(json.writeValueAsString(payload)));}
        catch(Exception failure){try{socket.close();}catch(Exception ignored){}}
    }
    private void missed(long cid,long recipient,boolean video){
        access.db.update("INSERT INTO missed_calls(connection_id,recipient,video) VALUES(?,?,?)",cid,recipient,video);
    }
    private void close(Link link,String reason){
        if(links.remove(link.id)==null)return;
        var event=Map.of("type",link.location?"stopped":"ended","id",link.id,"reason",reason,"cid",link.cid);
        emit(online.get(link.from),event);emit(online.get(link.to),event);
        if(!link.location&&!link.accepted&&Set.of("timeout","cancelled","disconnected").contains(reason))
            missed(link.cid,link.to,link.video);
    }
    @Override public void afterConnectionEstablished(WebSocketSession socket){
        socket.setTextMessageSizeLimit(65536);
        socket.getAttributes().put("opened",clock.millis());
    }
    @Override public synchronized void afterConnectionClosed(WebSocketSession socket,CloseStatus status){
        long id=(long)socket.getAttributes().get("uid");
        if(online.remove(id,socket))
            for(Link link:List.copyOf(links.values()))if(link.from==id||link.to==id)close(link,"disconnected");
    }
    @Override protected synchronized void handleTextMessage(WebSocketSession socket,TextMessage message)throws Exception{
        try{
            var attrs=socket.getAttributes();
            long now=clock.millis();
            if(now-(long)attrs.get("opened")>=10000){attrs.put("opened",now);attrs.put("count",0);}
            int count=(int)attrs.getOrDefault("count",0)+1;
            if(count>120){socket.close(CloseStatus.POLICY_VIOLATION);return;}
            attrs.put("count",count);
            JsonNode data=json.readTree(message.getPayload());
            String type=data.path("type").asText();
            long user=uid(socket);
            if(online.get(user)!=socket){
                Object csrf=((HttpSession)attrs.get("session")).getAttribute("csrf");
                if(!"hello".equals(type)||csrf==null||!csrf.equals(data.path("csrf").asText())||access.settings.demo){
                    socket.close(CloseStatus.POLICY_VIOLATION);return;
                }
                var previous=online.get(user);
                if(previous!=null){
                    afterConnectionClosed(previous,CloseStatus.NORMAL);
                    previous.close(CloseStatus.NORMAL);
                }
                online.put(user,socket);emit(socket,Map.of("type","ready"));return;
            }
            long cid=data.path("cid").asLong();
            long peer=access.peer(user,cid);
            String id=data.path("id").asText();
            if(!id.matches("[0-9a-f-]{36}"))throw new IllegalArgumentException();
            Link link=links.get(id);
            if(type.equals("ring")||type.equals("share")){
                boolean location=type.equals("share"),video=data.path("video").asBoolean();
                if(link!=null)throw new IllegalArgumentException();
                if(!location){
                    String key=user+":"+cid;
                    if(nextRing.getOrDefault(key,0L)>now){emit(socket,Map.of("type","error","reason","Please wait before calling again"));return;}
                    nextRing.put(key,now+10000);
                }
                if(!valid(peer)){
                    if(!location)missed(cid,peer,video);
                    emit(socket,Map.of("type","error","reason","Your connection is offline"));return;
                }
                for(Link active:links.values()){
                    if(location?active.location&&active.from==user:!active.location&&
                       (active.from==user||active.to==user||active.from==peer||active.to==peer)){
                        emit(socket,Map.of("type","error","reason","Another session is active"));return;
                    }
                }
                int minutes=data.path("minutes").asInt(-1);
                if(location&&!Set.of(0,15,30,60).contains(minutes))throw new IllegalArgumentException();
                link=new Link(user,peer,cid,now+(location?(minutes==0?300000:minutes*60000L):45000),id);
                link.location=location;link.video=video;link.once=minutes==0;
                links.put(id,link);
                if(!location)emit(online.get(peer),Map.of("type","ring","cid",cid,"id",id,"video",video));
                else emit(socket,Map.of("type","sharing","cid",cid,"id",id,"until",link.until));
                return;
            }
            if(link==null||link.cid!=cid||!(link.from==user&&link.to==peer||link.from==peer&&link.to==user))return;
            if(now>=link.until||!valid(peer)){close(link,"timeout");return;}
            if(link.location){
                if(link.from!=user)return;
                if(type.equals("stop")){close(link,"stopped");return;}
                if(!type.equals("position")||link.once&&link.accepted)return;
                double lat=Geo.coordinate(data.path("lat").asText(),90),lng=Geo.coordinate(data.path("lng").asText(),180);
                link.accepted=true;
                emit(online.get(peer),Map.of("type","position","lat",lat,"lng",lng,"cid",cid,"until",link.until,"id",id,"once",link.once));
                return;
            }
            if(type.equals("end")){
                close(link,link.accepted?"ended":link.from==user?"cancelled":"declined");return;
            }
            if(type.equals("accept")&&!link.accepted&&link.to==user){
                link.accepted=true;link.until=now+7200000;
                emit(online.get(peer),Map.of("type","accept","id",id,"cid",cid));return;
            }
            if(link.accepted&&Set.of("offer","answer","ice","restart").contains(type)){
                if(type.equals("offer")&&link.from!=user||type.equals("answer")&&link.to!=user)return;
                emit(online.get(peer),Map.of("type",type,"id",id,"cid",cid,"value",data.path("value")));
            }
        }catch(Exception ex){emit(socket,Map.of("type","error","reason","Session unavailable or unauthorized"));}
    }
    synchronized void revoke(long uid){
        for(Link link:List.copyOf(links.values()))
            if(link.from==uid||link.to==uid)close(link,"revoked");
        var ws=online.remove(uid);
        if(ws!=null)try{ws.close(CloseStatus.POLICY_VIOLATION);}catch(Exception ignored){}
    }
    @Scheduled(fixedDelay=2000)
    synchronized void sweep(){
        long now=clock.millis();
        nextRing.values().removeIf(time->time<=now);
        for(Link link:List.copyOf(links.values())){
            if(link.until<=now){close(link,"timeout");continue;}
            try{
                if(!valid(link.from)||!valid(link.to)||access.peer(link.from,link.cid)!=link.to)close(link,"revoked");
            }catch(RuntimeException denied){close(link,"revoked");}
        }
    }
}
