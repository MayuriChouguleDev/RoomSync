package com.roomsync;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties={
 "spring.datasource.url=jdbc:h2:mem:demo_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
 "spring.datasource.username=sa","spring.datasource.password=",
 "PHOTO_VOLUME=","DEV_MAILBOX=false","roomsync.demo.enabled=true","roomsync.environment=demo","roomsync.admin.email=",
 "roomsync.admin.password=","roomsync.mail.key=","roomsync.billing.mode=disabled",
 "roomsync.require-email-verification=false","roomsync.public-url=http://localhost:8080"})
@AutoConfigureMockMvc
class DemoTest {
    @Autowired MockMvc mvc;
    @Test void demoOnly()throws Exception{
        mvc.perform(post("/api/auth/register").contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/login").contentType("application/json").content("{}")).andExpect(status().isForbidden());
        var result=mvc.perform(post("/api/auth/demo")).andExpect(status().isOk())
            .andExpect(jsonPath("$.profile.guest").value(true)).andReturn();
        var session=(MockHttpSession)result.getRequest().getSession();
        mvc.perform(get("/api/rooms").session(session)).andExpect(jsonPath("$[0].sample").value(true));
        mvc.perform(get("/api/connections").session(session)).andExpect(jsonPath("$[0].person.sample").value(true));
    }
}
