package com.roomsync;
import java.io.IOException;
import java.net.URI;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.stereotype.Component;
import com.fasterxml.jackson.databind.ObjectMapper;
@Component
public class RequestGuard extends OncePerRequestFilter{
 private final CloudSettings config;private final ObjectMapper json;
 private record Window(long epoch,int count){}
 private final ConcurrentHashMap<String,Window> counters=new ConcurrentHashMap<>();
 public RequestGuard(CloudSettings c,ObjectMapper j){config=c;json=j;}
 private void error(HttpServletResponse r,int status,String message)throws IOException{r.setStatus(status);r.setContentType("application/json");json.writeValue(r.getWriter(),Map.of("message",message));}
 @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
    res.setHeader("X-Content-Type-Options","nosniff");res.setHeader("X-Frame-Options","DENY");res.setHeader("Referrer-Policy","no-referrer");
    res.setHeader("Permissions-Policy","camera=(), microphone=(), geolocation=()");
    res.setHeader("Content-Security-Policy","default-src 'self'; style-src 'self' 'unsafe-inline'; script-src 'self'; img-src 'self' data:; object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'self'");
    String path=req.getRequestURI(),method=req.getMethod();boolean unsafe=!Set.of("GET","HEAD","OPTIONS").contains(method);
    if(path.startsWith("/api/")){res.setHeader("Cache-Control","no-store");if(unsafe&&!path.equals("/api/billing/webhook")){
       String origin=req.getHeader("Origin");String expected=config.publicUrl.replaceAll("/$","");
       boolean local=expected.startsWith("http://localhost")||expected.startsWith("http://127.0.0.1");
       if(origin!=null&&!origin.equals(expected)&&!(local&&(origin.equals("http://localhost:5173")||origin.equals("http://127.0.0.1:5173")||origin.equals("http://127.0.0.1:8080")))){error(res,403,"Origin not allowed");return;}
       int limit=path.startsWith("/api/auth/")?30:path.startsWith("/api/billing/")?15:180;long minute=System.currentTimeMillis()/60000;
       String key=req.getRemoteAddr()+"|"+(path.startsWith("/api/auth/")?"auth":path.startsWith("/api/billing/")?"billing":"write");
       if(counters.size()>10000)counters.entrySet().removeIf(e->e.getValue().epoch()!=minute);
       Window w=counters.compute(key,(k,v)->new Window(minute,v==null||v.epoch()!=minute?1:v.count()+1));
       if(w.count()>limit){res.setHeader("Retry-After","60");error(res,429,"Too many requests. Try again in a minute.");return;}
    }}
    chain.doFilter(req,res);
 }
}
