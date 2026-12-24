package com.roomsync;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
@RequestMapping("/api")
public class PublicController {
 private final CloudSettings config;private final DbAccess access;
 public PublicController(CloudSettings c,DbAccess a){config=c;access=a;}
 @org.springframework.beans.factory.annotation.Value("${MAPTILER_PUBLIC_KEY:}") String tiles;
 @GetMapping("/public/config") public Map<String,Object> config(){return Map.of("mapKey",tiles,"production","production".equals(config.environment),"demoEnabled",config.demo,"billingMode",config.billingReady()?config.billingMode:"disabled","mailEnabled",config.mailReady(),"requireEmail",config.requireEmail,"contactEmail",config.contact);}
 @GetMapping("/health") public Map<String,Object> health(){access.db.queryForObject("SELECT 1",Integer.class);return Map.of("status","ok");}
}
