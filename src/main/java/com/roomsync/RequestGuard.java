package com.roomsync;
import java.io.IOException;
import java.net.URI;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
@Component
public class RequestGuard extends OncePerRequestFilter{
 private final CloudSettings config;private final ObjectMapper json;
 private record Window(long epoch,int count){}
 private final ConcurrentHashMap<String,Window> counters=new ConcurrentHashMap<>();
 public RequestGuard(CloudSettings c,ObjectMapper j){config=c;json=j;}
 private void error(HttpServletResponse r,int status,String message)throws IOException{r.setStatus(status);r.setContentType("application/json");json.writeValue(r.getWriter(),Map.of("message",message));}
 @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
    res.setHeader("X-Content-Type-Options","nosniff");res.setHeader("X-Frame-Options","DENY");res.setHeader("Referrer-Policy","strict-origin");
    res.setHeader("Permissions-Policy","camera=(self), microphone=(self), geolocation=(self)");
    res.setHeader("Content-Security-Policy","default-src 'self'; connect-src 'self' https://api.maptiler.com; style-src 'self' 'unsafe-inline'; script-src 'self'; img-src 'self' data: blob: https://tile.openstreetmap.org https://api.maptiler.com; object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'self'");
    if(req.isSecure())res.setHeader("Strict-Transport-Security","max-age=31536000");
    String path=req.getRequestURI(),method=req.getMethod();boolean unsafe=!Set.of("GET","HEAD","OPTIONS").contains(method);
    if(path.startsWith("/api/") && (path.contains(";") || path.contains("%") || path.contains("//"))){error(res,400,"Invalid path");return;}
    if(config.demo && path.startsWith("/api/auth/") && !Set.of("/api/auth/demo","/api/auth/logout").contains(path)){
       error(res,403,"Use the demo sign-in in this environment");return;
    }
    if(path.startsWith("/api/")){res.setHeader("Cache-Control","no-store");if(unsafe&&!path.equals("/api/billing/webhook")){
       String origin=req.getHeader("Origin");String expected=config.publicUrl.replaceAll("/$","");
       boolean local=Set.of("localhost","127.0.0.1").contains(URI.create(expected).getHost());
       if("cross-site".equals(req.getHeader("Sec-Fetch-Site")) ||
          (origin==null && path.startsWith("/api/auth/") && "production".equals(config.environment))){
         error(res,403,"Same-origin request required");return;
       }
       if(origin!=null&&!origin.equals(expected)&&!(local&&(origin.equals("http://localhost:5173")||origin.equals("http://127.0.0.1:5173")||origin.equals("http://127.0.0.1:8080")))){error(res,403,"Origin not allowed");return;}
       int limit=path.startsWith("/api/auth/")?30:path.startsWith("/api/billing/")?15:180;long minute=System.currentTimeMillis()/60000;
       String key=req.getRemoteAddr()+"|"+(path.startsWith("/api/auth/")?"auth":path.startsWith("/api/billing/")?"billing":"write");
       if(counters.size()>10000)counters.entrySet().removeIf(e->e.getValue().epoch()!=minute);
       Window w=counters.compute(key,(k,v)->new Window(minute,v==null||v.epoch()!=minute?1:v.count()+1));
       if(w.count()>limit){res.setHeader("Retry-After","60");error(res,429,"Too many requests. Try again in a minute.");return;}
    }}
    String requestId=UUID.randomUUID().toString();
    res.setHeader("X-Request-ID",requestId);
    try {
      chain.doFilter(req,res);
      if(res.getStatus()>=500)logger.error("http_failure request="+requestId+" status="+res.getStatus());
    } catch(ServletException|IOException|RuntimeException failure){
      logger.error("http_failure request="+requestId+" type="+failure.getClass().getSimpleName());
      throw failure;
    }
 }
}
