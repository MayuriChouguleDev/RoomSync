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
 public boolean mailReady(){return !mailKey.isBlank()&&!mailSender.isBlank();}
 public boolean billingReady(){
   return (billingMode.equals("test")||billingMode.equals("live")) && billingKey.startsWith("rzp_"+billingMode+"_")&&!billingSecret.isBlank()&&!webhookSecret.isBlank()&&plusPlan.matches("plan_[A-Za-z0-9]+")&&proPlan.matches("plan_[A-Za-z0-9]+")&&!plusPlan.equals(proPlan);
 }
}
