package com.roomsync;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import tools.jackson.databind.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.*;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

@SpringBootTest(properties={"roomsync.demo.enabled=false","roomsync.environment=development",
    "roomsync.admin.email=","roomsync.admin.password=","roomsync.mail.key=","roomsync.billing.mode=disabled",
    "roomsync.require-email-verification=false","roomsync.public-url=http://localhost:8080",
    "roomsync.ml.url=http://127.0.0.1:1","spring.flyway.baseline-on-migrate=false"})
@AutoConfigureMockMvc
class WorkflowTest {
    @org.junit.jupiter.api.io.TempDir static java.nio.file.Path objects;
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties){
        properties.add("PHOTO_S3_BUCKET",()->"");
        properties.add("PHOTO_VOLUME",()->objects.toString());
        properties.add("DEV_MAILBOX",()->false);
        String pass=System.getenv("RS_TEST_PASSWORD");
        properties.add("spring.datasource.url",()->pass==null?
            "jdbc:h2:mem:workflow;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE":
            "jdbc:postgresql://127.0.0.1:15483/rs_check");
        properties.add("spring.datasource.username",()->pass==null?"sa":"rs_test");
        properties.add("spring.datasource.password",()->pass==null?"":pass);
    }
    @Autowired MockMvc mvc;
    // Each JUnit instance represents an independent test client behind its own address.
    private static final java.util.concurrent.atomic.AtomicInteger clients=new java.util.concurrent.atomic.AtomicInteger();
    private final String clientIp="192.0.2."+clients.incrementAndGet();
    private final org.springframework.test.web.servlet.request.RequestPostProcessor address=req->{
        req.setRemoteAddr(clientIp);return req;
    };
    @Autowired ObjectMapper json;
    @Autowired MountedPhotos photos;
    @Autowired JdbcTemplate db;
    @Autowired CloudSettings settings;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean BillingService billing;
    record User(MockHttpSession session,long id,String token){}
    JsonNode request(User user,AbstractMockHttpServletRequestBuilder<?> req,Object body,int status) throws Exception {
        if(user!=null)req.session(user.session).header("X-CSRF-Token",user.token);
        if(body!=null)req.contentType("application/json").content(json.writeValueAsBytes(body));
        var response=mvc.perform(req.with(address)).andExpect(status().is(status)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }
    User register(String name)throws Exception{
        var data=Map.of("name",name,"email",UUID.randomUUID()+"@example.test","password","Testing-only-234","acceptTerms",true);
        var result=mvc.perform(post("/api/auth/register").with(address).contentType("application/json")
            .content(json.writeValueAsBytes(data))).andExpect(status().isOk()).andReturn();
        var value=json.readTree(result.getResponse().getContentAsByteArray());
        return new User((MockHttpSession)result.getRequest().getSession(),value.at("/profile/id").asLong(),value.get("csrf").asText());
    }
    @Test void eraseOnlySelfAndRetryMedia() throws Exception {
        User owner=register("Delete fixture"),peer=register("Survivor");
        String endpoint="/api/auth/delete";
        var body=Map.of("password","Testing-only-234","confirm","DELETE MY ACCOUNT");
        var stale=new MockHttpSession();
        stale.setAttribute("uid",owner.id);stale.setAttribute("epoch",owner.session.getAttribute("epoch"));
        mvc.perform(post(endpoint).session(owner.session).contentType("application/json").content(json.writeValueAsBytes(body))).andExpect(status().isForbidden());
        request(owner,post(endpoint),Map.of("password","Incorrect-234","confirm","DELETE MY ACCOUNT"),400);
        request(owner,post(endpoint),Map.of("password","Testing-only-234","confirm","DELETE"),400);
        request(peer,post(endpoint),Map.of("password","Testing-only-234","confirm","DELETE MY ACCOUNT","id",owner.id),400);
        db.update("UPDATE accounts SET role='ADMIN' WHERE id=?",owner.id);
        request(owner,post(endpoint),body,403);
        db.update("UPDATE accounts SET role='USER' WHERE id=?",owner.id);
        long sub=access.insert("INSERT INTO subscriptions(user_id,plan_code,provider,status,amount_paise) VALUES(?,'PLUS','razorpay-test','ACTIVE',100)",owner.id);
        request(owner,post(endpoint),body,409);
        db.update("UPDATE subscriptions SET status='CANCELLED' WHERE id=?",sub);
        db.update("INSERT INTO payment_receipts(payment_id,subscription_id) VALUES(?,?)",UUID.randomUUID().toString(),sub);
        long room=access.insert("INSERT INTO rooms(owner_id,title,area,city,rent,deposit,available,type,description,image) VALUES(?,'Test','A','B',1000,500,'Now','Room','Test','image')",owner.id);
        String key=UUID.randomUUID()+".jpg";
        var folder=java.nio.file.Files.createDirectory(objects.resolve(key));
        var obstacle=java.nio.file.Files.createFile(folder.resolve("retry"));
        db.update("INSERT INTO room_photos(room_id,position_no,photo,object_key) VALUES(?,0,?,?)",room,new byte[]{1},key);
        long cid=access.insert("INSERT INTO connections(sender,receiver,status) VALUES(?,?,'ACCEPTED')",owner.id,peer.id);
        db.update("INSERT INTO messages(connection_id,sender,body) VALUES(?,?,'Private')",cid,peer.id);
        db.update("INSERT INTO visits(room_id,connection_id,guest_id,proposed_by,starts,mode,state,address) VALUES(?,?,?,?,?,'IN_PERSON','ACCEPTED','Private')",room,cid,peer.id,peer.id,System.currentTimeMillis()+600000);
        long group=access.insert("INSERT INTO households(leader,title,preference,capacity) VALUES(?,'Home','Private',3)",owner.id);
        for(User member:List.of(owner,peer)){
            db.update("INSERT INTO household_members(household,member_id,membership) VALUES(?,?,'JOINED')",group,member.id);
            db.update("INSERT INTO household_chat(household,sender,body) VALUES(?,?,'Test')",group,member.id);
        }
        request(owner,post(endpoint),body,200);
        assertTrue(owner.session.isInvalid());
        mvc.perform(get("/api/me").session(stale)).andExpect(status().isUnauthorized());
        request(peer,get("/api/me"),null,200);
        assertEquals(peer.id,db.queryForObject("SELECT leader FROM households WHERE id=?",Long.class,group));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM household_chat WHERE household=?",Integer.class,group));
        assertTrue(access.rows("SELECT id FROM accounts WHERE id=?",owner.id).isEmpty());
        assertTrue(access.rows("SELECT id FROM rooms WHERE id=?",room).isEmpty());
        assertTrue(access.rows("SELECT id FROM messages WHERE connection_id=?",cid).isEmpty());
        assertTrue(access.rows("SELECT id FROM visits WHERE connection_id=?",cid).isEmpty());
        assertTrue(access.rows("SELECT payment_id FROM payment_receipts WHERE subscription_id=?",sub).isEmpty());
        photos.cleanup();
        assertEquals(1,db.queryForObject("SELECT attempts FROM media_cleanup WHERE object_key=?",Integer.class,key));
        java.nio.file.Files.delete(obstacle);
        db.update("UPDATE media_cleanup SET retry_at=0 WHERE object_key=?",key);
        photos.cleanup();
        assertFalse(java.nio.file.Files.exists(folder));
        assertTrue(access.rows("SELECT object_key FROM media_cleanup WHERE object_key=?",key).isEmpty());
    }

    @Test void boundaries() throws Exception {
        User u=register("Isha Mehta");
        mvc.perform(put("/api/profile").session(u.session).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        request(u,put("/api/profile").header("Origin","https://other.example"),Map.of(),403);
        request(u,get("/api/admin/users"),null,403);
        request(null,post("/api/auth/demo"),Map.of(),404);
        request(u,get("/api/rooms"),null,200);
        request(u,get("/api/connections"),null,200);
        db.update("UPDATE accounts SET session_epoch=session_epoch+1 WHERE id=?",u.id);
        request(u,get("/api/me"),null,401);
        mvc.perform(get("/favicon.svg")).andExpect(status().isOk())
            .andExpect(header().string("Permissions-Policy","camera=(self), microphone=(self), geolocation=(self)"));
    }
    @Test void verifyOnce() throws Exception {
        User u=register("Verify");
        settings.requireEmail=true;
        try{
            request(u,get("/api/rooms"),null,403);
            String token=UUID.randomUUID().toString();
            String hash=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(token.getBytes()));
            db.update("INSERT INTO account_tokens(token_hash,user_id,purpose,expires_at) VALUES(?,?,'VERIFY',?)",
                hash,u.id,java.sql.Timestamp.from(java.time.Instant.now().plusSeconds(300)));
            request(null,post("/api/auth/verify"),Map.of("token",token),200);
            request(null,post("/api/auth/verify"),Map.of("token",token),400);
            request(u,get("/api/rooms"),null,200);
        }finally{settings.requireEmail=false;}
    }
    @Test void history()throws Exception{
        var a=register("One");var b=register("Two");var c=register("Three");
        request(a,put("/api/profile"),Map.of(),200);
        request(b,put("/api/profile"),Map.of(),200);
        long id=request(a,post("/api/connections/"+b.id),Map.of(),200).get("id").asLong();
        String path="/api/messages/"+id;
        request(a,post(path),Map.of("body","early"),403);
        request(b,post("/api/connections/"+id+"/respond"),Map.of("accept",true),200);
        request(a,post(path),Map.of("body","first"),200);
        var last=request(b,post(path),Map.of("body","second"),200);
        assertEquals("second",request(a,get(path+"?limit=1"),null,200).at("/0/body").asText());
        assertEquals("first",request(b,get(path+"?before="+last.get("id")),null,200).at("/0/body").asText());
        assertEquals(1,request(a,get("/api/connections"),null,200).at("/0/unread").asInt());
        request(c,post(path+"/read/"+last.get("id")),Map.of(),404);
        request(a,post(path+"/read/"+last.get("id")),Map.of(),200);
        assertEquals(0,request(a,get("/api/connections"),null,200).at("/0/unread").asInt());
        request(c,get(path),null,404);
        request(b,post("/api/block/"+a.id),Map.of(),200);
        request(a,get(path),null,403);
    }

    @Test void vacancyLifecycle()throws Exception{
        User host=register("Tenant"),seeker=register("Seeker"),admin=register("Reviewer");
        db.update("UPDATE accounts SET role='ADMIN' WHERE id=?",admin.id);
        request(host,put("/api/profile"),Map.of("intentions",List.of("Have a spare room")),200);
        request(seeker,put("/api/profile"),Map.of("intentions",List.of("Find a room","Find a flatmate"),"sleep","Early bird"),200);
        request(host,post("/api/profile/review"),Map.of(),200);
        String review="/api/admin/users/"+host.id+"/review";
        var decision=Map.of("state","APPROVED","note","Content checked");
        request(seeker,post(review),decision,403);
        request(admin,post(review),decision,200);
        request(admin,post(review),decision,409);
        assertEquals("APPROVED",request(host,get("/api/me"),null,200).at("/profile/profileReview").asText());
        String unique=UUID.randomUUID().toString();
        var room=new HashMap<String,Object>(Map.of("title",unique,"city","Pune","area","Baner","description","Sunny balcony",
            "rent",14500,"maintenance",500,"facilities",List.of("Wi-Fi","Water purifier"),"sleep","Early bird",
            "paidFacilities",List.of("Parking"),"houseRules","Quiet after ten"));
        room.put("mapLat",18.551267);room.put("mapLng",73.771233);
        String path="/api/rooms/"+request(host,post("/api/rooms"),room,200).get("id");
        request(host,post("/api/rooms"),room,409);
        request(seeker,put(path),room,404);
        request(seeker,delete(path),null,404);
        request(seeker,put(path+"/state"),Map.of("state","FILLED"),404);
        room.put("deposit",30000);
        request(host,put(path),room,200);
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(25,25,1),"png",bytes);
        var photo=new MockMultipartFile("photo","room.png","image/png",bytes.toByteArray());
        request(seeker,multipart(path+"/photo").file(photo),null,404);
        request(host,multipart(path+"/photo").file(photo).file(photo),null,200);
        try(var files=java.nio.file.Files.list(objects)){assertEquals(2,files.count());}
        request(host,multipart(path+"/photo").file(new MockMultipartFile("photo",new byte[]{1})),null,400);
        String search="/api/rooms?q="+unique+"&facility=Wi-Fi&listedBy=TENANT&maxRent=15000";
        assertTrue(request(seeker,get(search),null,200).isEmpty());
        request(seeker,get(path+"/photo"),null,404);
        request(admin,post(path.replace("/api/","/api/admin/")+"/review"),Map.of("state","APPROVED","note","private"),200);
        assertTrue(request(seeker,get(search.replace("15000","12000")),null,200).isEmpty());
        var result=request(seeker,get(search),null,200).get(0);
        request(seeker,post(path+"/open"),Map.of(),200);
        assertEquals(1,request(host,get("/api/rooms?mine=true"),null,200).at("/0/detailOpens").asInt());
        assertEquals(18.55,result.get("mapLat").asDouble());
        assertEquals(1,request(seeker,get(search+"&radius=1").header("X-Search-Lat","18.55").header("X-Search-Lng","73.77"),null,200).size());
        assertEquals(0,request(seeker,get(search+"&radius=1").header("X-Search-Lat","18.59").header("X-Search-Lng","73.77"),null,200).size());
        request(seeker,get(search+"&radius=9"),null,400);
        assertEquals(2,result.get("photoCount").asInt());
        assertEquals(30000,result.get("deposit").asInt());
        assertEquals("Early bird",result.at("/compatibility/matches/0").asText());
        assertFalse(result.has("reviewNote"));
        mvc.perform(get(path+"/photo?position=1").session(seeker.session)).andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"));
        long id=request(seeker,post("/api/connections/"+host.id),Map.of(),200).get("id").asLong();
        request(host,post("/api/connections/"+id+"/respond"),Map.of("accept",true),200);
        long starts=System.currentTimeMillis()+86400000;
        var v=request(seeker,post("/api/visits"),Map.of("roomId",result.get("id"),"connectionId",id,"mode","IN_PERSON","starts",starts),200);
        String visit="/api/visits/"+v.get("id");
        request(seeker,put(visit),Map.of("action","ACCEPT","revision",0),403);
        request(admin,put(visit),Map.of("action","ACCEPT","revision",0),404);
        request(host,put(visit),Map.of("action","ACCEPT","revision",0),200);
        request(seeker,put(visit),Map.of("action","ADDRESS","revision",1,"address","test"),403);
        request(host,put(visit),Map.of("action","ADDRESS","revision",1,"address","Private gate"),200);
        assertEquals("Private gate",request(seeker,get("/api/visits"),null,200).at("/0/address").asText());
        assertTrue(request(admin,get("/api/visits"),null,200).isEmpty());
        request(host,put(visit),Map.of("action","RESCHEDULE","revision",2,"starts",starts+600000),200);
        assertTrue(request(seeker,get("/api/visits"),null,200).at("/0/address").isNull());
        request(seeker,put(visit),Map.of("action","CANCEL","revision",3),200);
        String chat="/api/messages/"+id;
        request(seeker,post(chat),Map.of("body","When is a good time?"),200);
        request(host,post(chat),Map.of("body","Saturday"),200);
        assertEquals(2,request(seeker,get(chat),null,200).size());
        request(admin,get(chat),null,404);
        for(String state:List.of("PAUSED","OPEN","FILLED")){
            request(host,put(path+"/state"),Map.of("state",state),200);
            assertEquals(state.equals("OPEN")?1:0,request(seeker,get(search),null,200).size());
        }
        request(seeker,get(path+"/photo?position=1"),null,404);
        request(host,delete(path+"/photo"),null,200);
        photos.cleanup();
        try(var files=java.nio.file.Files.list(objects)){assertEquals(0,files.count());}
        request(host,delete(path),null,200);
        request(host,put(path),room,404);
        assertTrue(request(host,get("/api/rooms?mine=true"),null,200).isEmpty());
    }

    @Test void loginRotatesSessionAndLogoutInvalidatesIt()throws Exception {
        var u=register("Session");
        String email=db.queryForObject("SELECT email FROM accounts WHERE id=?",String.class,u.id);
        var result=mvc.perform(post("/api/auth/login").session(u.session)
            .contentType("application/json").content(json.writeValueAsBytes(Map.of("email",email,"password","Testing-only-234"))))
            .andExpect(status().isOk()).andReturn();
        var current=(MockHttpSession)result.getRequest().getSession();
        assertTrue(u.session.isInvalid());
        String csrf=json.readTree(result.getResponse().getContentAsByteArray()).get("csrf").asText();
        assertNotEquals(u.token,csrf);
        mvc.perform(post("/api/auth/logout").session(current).header("X-CSRF-Token",u.token)).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").session(current).header("X-CSRF-Token",csrf)).andExpect(status().isOk());
        assertTrue(current.isInvalid());
    }

    @Test void concurrentQuota()throws Exception {
        var user=register("Concurrent");
        request(user,put("/api/profile"),Map.of(),200);
        var listing=Map.of("title","Room","city","Pune","area","Baner","description","Shared home");
        var gate=new java.util.concurrent.CyclicBarrier(2);
        java.util.concurrent.Callable<Integer> attempt=()->{
            gate.await(10,java.util.concurrent.TimeUnit.SECONDS);
            return mvc.perform(post("/api/rooms").session(user.session).header("X-CSRF-Token",user.token)
                .contentType("application/json").content(json.writeValueAsBytes(listing)))
                .andReturn().getResponse().getStatus();
        };
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var first=pool.submit(attempt);
            var second=pool.submit(attempt);
            assertEquals(List.of(200,409),java.util.stream.Stream.of(first.get(),second.get()).sorted().toList());
        }
    }

    @Test void lastPlaceAndPrivacy()throws Exception{
        User host=register("Lead"),a=register("First"),b=register("Second");
        for(User user:List.of(host,a,b))
            request(user,put("/api/profile"),Map.of("confirmed",true,"remote","Home","mandatory",List.of("remote")),200);
        String group="/api/groups/"+request(host,post("/api/groups"),Map.of("title","Shared search","preference","2 BHK","capacity",2),200).get("id");
        for(User user:List.of(a,b)){
            long cid=request(host,post("/api/connections/"+user.id),Map.of(),200).get("id").asLong();
            request(user,post("/api/connections/"+cid+"/respond"),Map.of("accept",true),200);
            request(host,post(group+"/invite/"+user.id),Map.of(),200);
            request(host,post(group+"/invite/"+user.id),Map.of(),409);
            request(user,get(group+"/chat"),null,404);
        }
        var gate=new java.util.concurrent.CyclicBarrier(2);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            java.util.function.Function<User,java.util.concurrent.Future<Integer>> join=user->pool.submit(()->{
                gate.await(10,java.util.concurrent.TimeUnit.SECONDS);
                return mvc.perform(post(group+"/accept").session(user.session).header("X-CSRF-Token",user.token))
                    .andReturn().getResponse().getStatus();
            });
            var x=join.apply(a);var y=join.apply(b);
            assertEquals(List.of(200,409),java.util.stream.Stream.of(x.get(),y.get()).sorted().toList());
            User member=x.get()==200?a:b, pending=member==a?b:a;
            request(member,delete(group+"/members/"+host.id),null,403);
            request(host,post(group+"/chat"),Map.of("body","Shared"),200);
            assertEquals(1,request(member,get(group+"/chat"),null,200).size());
            var summary=request(host,get("/api/groups"),null,200).get(0);
            assertEquals(40000,summary.get("maximum").asInt());
            assertEquals(100,summary.get("score").asInt());
            request(pending,delete(group+"/members/"+pending.id),null,200);
            request(host,delete(group+"/members/"+member.id),null,200);
            request(member,get(group+"/chat"),null,404);
            request(host,delete(group+"/members/"+host.id),null,200);
        }
    }

    @Test void signedTestReceiptDoesNotActivatePlan()throws Exception{
        User u=register("Subscriber"),other=register("Outsider");
        String unique=UUID.randomUUID().toString().replace("-","");
        String sid="sub_"+unique,payment="pay_"+unique;
        String oldMode=settings.billingMode,oldSecret=settings.billingSecret,oldKey=settings.billingKey,
            oldWebhook=settings.webhookSecret,oldPlus=settings.plusPlan,oldPro=settings.proPlan;
        try{
            settings.billingMode="test";settings.billingKey="rzp_test_"+unique;
            settings.billingSecret=UUID.randomUUID().toString();settings.webhookSecret=UUID.randomUUID().toString();
            settings.plusPlan="plan_"+unique;settings.proPlan="plan_other"+unique;
            db.update("INSERT INTO subscriptions(user_id,plan_code,provider_subscription_id,provider,status,amount_paise) VALUES(?,'PLUS',?,'razorpay-test','PENDING',19900)",u.id,sid);
            long id=db.queryForObject("SELECT id FROM subscriptions WHERE provider_subscription_id=?",Long.class,sid);
            var mac=javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(settings.billingSecret.getBytes(),"HmacSHA256"));
            var payload=Map.of("razorpay_payment_id",payment,"razorpay_signature",
                HexFormat.of().formatHex(mac.doFinal((payment+"|"+sid).getBytes())));
            String path="/api/billing/confirm/"+id;
            request(other,post(path),payload,404);
            request(u,post(path),Map.of("razorpay_payment_id",payment,"razorpay_signature","invalid"),403);
            request(u,post(path),payload,200);request(u,post(path),payload,200);
            assertEquals(1,request(u,get("/api/billing/receipts"),null,200).size());
            assertTrue(request(other,get("/api/billing/receipts"),null,200).isEmpty());
            assertEquals("FREE",request(u,get("/api/billing/status"),null,200).get("plan").asText());
            request(null,post("/api/billing/webhook").header("X-Razorpay-Signature","invalid"),Map.of(),403);
            String event=json.writeValueAsString(Map.of("event","subscription.charged","payload",
                Map.of("subscription",Map.of("entity",Map.of("id",sid)))));
            mac.init(new javax.crypto.spec.SecretKeySpec(settings.webhookSecret.getBytes(),"HmacSHA256"));
            String signature=HexFormat.of().formatHex(mac.doFinal(event.getBytes()));
            var provider=json.createObjectNode().put("id",sid).put("plan_id",settings.plusPlan)
                .put("status","active").put("paid_count",1).put("current_end",java.time.Instant.now().getEpochSecond()+3600);
            org.mockito.Mockito.doReturn(provider).when(billing).providerCall("GET","/subscriptions/"+sid,null);
            for(int i=0;i<2;i++)
                mvc.perform(post("/api/billing/webhook").header("X-Razorpay-Signature",signature)
                    .header("X-Razorpay-Event-Id",unique).contentType("application/json").content(event)).andExpect(status().isOk());
            org.mockito.Mockito.verify(billing).providerCall("GET","/subscriptions/"+sid,null);
            assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM billing_events WHERE event_id=?",Integer.class,unique));
            assertEquals("PLUS",request(u,get("/api/billing/status"),null,200).get("plan").asText());
            db.update("UPDATE subscriptions SET period_end=? WHERE id=?",java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(60)),id);
            assertEquals("FREE",request(u,get("/api/billing/status"),null,200).get("plan").asText());
        }finally{
            settings.billingMode=oldMode;settings.billingSecret=oldSecret;settings.billingKey=oldKey;
            settings.webhookSecret=oldWebhook;settings.plusPlan=oldPlus;settings.proPlan=oldPro;
        }
    }

    @Test void matchingPrivacyAndConstraints()throws Exception{
        String key=UUID.randomUUID().toString();
        User me=register("Viewer"),flex=register(key+"1"),strict=register(key+"2");
        request(me,put("/api/profile"),Map.of("confirmed",true,"wake","Before 7"),200);
        request(flex,put("/api/profile"),Map.of("confirmed",true,"wake","After 9"),200);
        request(strict,put("/api/profile"),Map.of("confirmed",true,"wake","After 9","mandatory",List.of("wake")),200);
        String path="/api/matches?q="+key;
        var list=request(me,get(path),null,200);
        assertEquals(1,list.size());
        assertEquals(flex.id,list.at("/0/id").asLong());
        assertFalse(list.get(0).has("email"));
        assertFalse(list.get(0).has("mandatory"));
        assertTrue(list.at("/0/match/scorable").asBoolean());
        request(flex,put("/api/profile"),Map.of("discoverable",false),200);
        assertTrue(request(me,get(path),null,200).isEmpty());
        request(me,put("/api/profile"),Map.of("mandatory",List.of("age")),400);
    }

    @Autowired DbAccess access;
    record Client(org.springframework.web.socket.WebSocketSession ws,List<String> events){}
    Client client(PrivateChannel channel,User u)throws Exception{
        var ws=org.mockito.Mockito.mock(org.springframework.web.socket.WebSocketSession.class);
        var attrs=new HashMap<String,Object>();
        attrs.put("session",u.session);attrs.put("uid",u.id);
        org.mockito.Mockito.when(ws.getAttributes()).thenReturn(attrs);
        org.mockito.Mockito.when(ws.isOpen()).thenReturn(true);
        List<String> events=new ArrayList<>();
        org.mockito.Mockito.doAnswer(inv->{
            events.add(json.readTree(((org.springframework.web.socket.TextMessage)inv.getArgument(0)).getPayload()).get("type").asText());
            return null;
        }).when(ws).sendMessage(org.mockito.ArgumentMatchers.any());
        channel.afterConnectionEstablished(ws);
        channel.handleTextMessage(ws,new org.springframework.web.socket.TextMessage(json.writeValueAsString(Map.of("type","hello","csrf",u.token))));
        return new Client(ws,events);
    }
    @Test void privateSessionExpiryAndBlock()throws Exception{
        var a=register("Caller");var b=register("Recipient");var other=register("Other");
        request(a,put("/api/profile"),Map.of(),200);request(b,put("/api/profile"),Map.of(),200);
        long cid=request(a,post("/api/connections/"+b.id),Map.of(),200).get("id").asLong();
        var channel=new PrivateChannel(access,json);
        var from=client(channel,a);var to=client(channel,b);var outsider=client(channel,other);
        String id=UUID.randomUUID().toString();
        java.util.function.Function<String,org.springframework.web.socket.TextMessage> frame=type->{
            try{return new org.springframework.web.socket.TextMessage(json.writeValueAsBytes(
                Map.of("id",id,"cid",cid,"type",type,"minutes",15,"lat",12.5,"lng",80.3)));}
            catch(Exception e){throw new RuntimeException(e);}
        };
        channel.handleTextMessage(from.ws,frame.apply("ring"));
        assertEquals(List.of("ready"),to.events);
        request(b,post("/api/connections/"+cid+"/respond"),Map.of("accept",true),200);
        request(other,get("/api/calls/"+cid+"/ice"),null,404);
        channel.handleTextMessage(outsider.ws,frame.apply("share"));
        channel.handleTextMessage(outsider.ws,frame.apply("ring"));
        assertEquals(List.of("ready"),to.events);
        channel.handleTextMessage(from.ws,frame.apply("share"));
        channel.handleTextMessage(from.ws,frame.apply("position"));
        assertEquals(List.of("ready","position"),to.events);
        channel.clock=java.time.Clock.offset(channel.clock,java.time.Duration.ofMinutes(16));
        channel.sweep();
        channel.handleTextMessage(from.ws,frame.apply("position"));
        assertEquals(List.of("ready","position","stopped"),to.events);
        channel.handleTextMessage(from.ws,frame.apply("ring"));
        channel.handleTextMessage(to.ws,frame.apply("end"));
        assertEquals("ended",from.events.getLast());
        channel.clock=java.time.Clock.offset(channel.clock,java.time.Duration.ofMinutes(1));
        channel.handleTextMessage(from.ws,frame.apply("ring"));
        channel.clock=java.time.Clock.offset(channel.clock,java.time.Duration.ofMinutes(1));
        channel.sweep();
        assertEquals(1,request(b,get("/api/calls/missed"),null,200).size());
        assertTrue(request(other,get("/api/calls/missed"),null,200).isEmpty());
        request(b,post("/api/block/"+a.id),Map.of(),200);
        assertTrue(request(b,get("/api/calls/missed"),null,200).isEmpty());
        channel.clock=java.time.Clock.offset(channel.clock,java.time.Duration.ofMinutes(1));
        channel.handleTextMessage(from.ws,frame.apply("ring"));
        channel.handleTextMessage(from.ws,frame.apply("share"));
        assertEquals(2,Collections.frequency(to.events,"ring"));
        assertEquals("error",from.events.getLast());
    }
}
