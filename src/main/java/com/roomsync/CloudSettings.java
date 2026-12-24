package com.roomsync;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CloudSettings {
 @Value("${roomsync.demo.enabled}") public boolean demo;
 @Value("${roomsync.admin.email}") public String adminEmail;
 @Value("${roomsync.admin.password}") public String adminPassword;
 @Value("${roomsync.public-url}") public String publicUrl;
 @Value("${roomsync.ml.url}") public String mlUrl;
 @Value("${roomsync.ml.token}") public String mlToken;
 @Value("${roomsync.billing.mode}") public String billingMode;
 @Value("${roomsync.billing.key-id}") public String billingKey;
 @Value("${roomsync.billing.key-secret}") public String billingSecret;
 @Value("${roomsync.billing.webhook-secret}") public String webhookSecret;
 @Value("${roomsync.billing.plus-plan}") public String plusPlan;
 @Value("${roomsync.billing.pro-plan}") public String proPlan;
 @Value("${roomsync.mail.key}") public String mailKey;
 @Value("${roomsync.mail.sender}") public String mailSender;
 @Value("${roomsync.require-email-verification}") public boolean requireEmail;
 @Value("${roomsync.contact-email}") public String contact;
 @Value("${roomsync.environment}") String environment;
 @Value("${server.servlet.session.cookie.secure}") boolean secure;
 @Value("${spring.datasource.url}") String jdbc;
 @Value("${DEV_MAILBOX:false}") boolean mailbox;
 @Value("${server.address}") String bind;
 @jakarta.annotation.PostConstruct
 void validate(){
   if(mailbox&&(!"development".equals(environment)||!"127.0.0.1".equals(bind)||!jdbc.startsWith("jdbc:h2:mem:")))
     throw new IllegalStateException("Development mailbox requires loopback and disposable H2");
   if(!java.util.Set.of("development","demo","production").contains(environment))
     throw new IllegalStateException("Unknown ROOMSYNC_ENV");
   if("production".equals(environment)){
     requireEmail=true;
     if(demo || !secure || !mailReady() || !jdbc.startsWith("jdbc:postgresql:") ||
        !publicUrl.matches("https://[a-zA-Z0-9.-]+(:[0-9]+)?/?"))
       throw new IllegalStateException("Production requires PostgreSQL, HTTPS, secure cookies, mail and demo disabled");
   }
   if(demo != "demo".equals(environment) || (demo && (!adminEmail.isBlank() || mailReady())))
     throw new IllegalStateException("Demo needs a dedicated environment without mail or admin");
 }
 public boolean mailReady(){return mailbox||!mailKey.isBlank()&&!mailSender.isBlank();}
 public boolean billingReady(){
   return billingMode.equals("test") && billingKey.startsWith("rzp_"+billingMode+"_")&&!billingSecret.isBlank()&&!webhookSecret.isBlank()&&plusPlan.matches("plan_[A-Za-z0-9]+")&&proPlan.matches("plan_[A-Za-z0-9]+")&&!plusPlan.equals(proPlan);
 }
}
