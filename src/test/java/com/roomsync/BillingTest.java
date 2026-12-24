package com.roomsync;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class BillingTest {
    @Test void renewalsFailuresAndExpiry(){
        var jdbc=mock(JdbcTemplate.class);
        var settings=new CloudSettings();
        settings.plusPlan="plan_fixture";
        var mapper=new ObjectMapper();
        var billing=new BillingService(new DbAccess(jdbc,settings),settings,mapper);
        var local=Map.<String,Object>of("id",7L,"planCode","PLUS","providerSubscriptionId","sub_fixture");
        var remote=mapper.createObjectNode().put("id","sub_fixture").put("plan_id",settings.plusPlan)
            .put("current_end",java.time.Instant.now().getEpochSecond()+600).put("paid_count",2);
        for(var pair:Map.of("active","ACTIVE","halted","HALTED","cancelled","CANCELLED","expired","EXPIRED").entrySet()){
            billing.updateFromProvider(local,remote.put("status",pair.getKey()));
            verify(jdbc).update(startsWith("UPDATE subscriptions"),eq(pair.getValue()),any(java.sql.Timestamp.class),eq(7L));
        }
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->billing.updateFromProvider(local,remote.put("id","sub_other")));
    }
}
