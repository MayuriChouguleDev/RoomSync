package com.roomsync;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import jakarta.servlet.http.HttpSession;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.*;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

@Configuration
@EnableWebSocket
public class InboxSocket extends TextWebSocketHandler implements WebSocketConfigurer, HandshakeInterceptor {
    private final DbAccess access;
    private final Map<WebSocketSession,Long> clients=new ConcurrentHashMap<>();
    private final PrivateChannel channel;
    public InboxSocket(DbAccess access,PrivateChannel channel){this.access=access;this.channel=channel;}
    @Override public void registerWebSocketHandlers(WebSocketHandlerRegistry registry){
        registry.addHandler(channel,"/api/private-events").addInterceptors(this)
            .setAllowedOrigins(access.settings.publicUrl.replaceAll("/$",""));
        registry.addHandler(this,"/api/inbox-events").addInterceptors(this)
            .setAllowedOrigins(access.settings.publicUrl.replaceAll("/$",""));
    }
    @Override public boolean beforeHandshake(ServerHttpRequest request,ServerHttpResponse response,
                                             WebSocketHandler handler,Map<String,Object> attributes){
        if(!(request instanceof ServletServerHttpRequest servlet)||
           !access.settings.publicUrl.replaceAll("/$","").equals(request.getHeaders().getOrigin()))return false;
        HttpSession session=servlet.getServletRequest().getSession(false);
        try{
            attributes.put("uid",access.id(session));
            attributes.put("session",session);
            return true;
        }catch(RuntimeException denied){return false;}
    }
    @Override public void afterHandshake(ServerHttpRequest req,ServerHttpResponse res,WebSocketHandler h,Exception e){}
    @Override public void afterConnectionEstablished(WebSocketSession socket){
        clients.put(socket,(long)socket.getAttributes().get("uid"));
    }
    @Override public void afterConnectionClosed(WebSocketSession socket,CloseStatus status){clients.remove(socket);}
    @Override protected void handleTextMessage(WebSocketSession socket,TextMessage ignored)throws Exception{
        socket.close(CloseStatus.POLICY_VIOLATION);
    }
    public void signal(long uid){
        clients.forEach((socket,recipient)->{
            if(recipient!=uid)return;
            try{
                if(!socket.isOpen()||access.id((HttpSession)socket.getAttributes().get("session"))!=uid)
                    throw new IllegalStateException();
                synchronized(socket){socket.sendMessage(new TextMessage("refresh"));}
            }catch(Exception e){
                clients.remove(socket);
                try{socket.close();}catch(Exception ignored){}
            }
        });
    }
}
