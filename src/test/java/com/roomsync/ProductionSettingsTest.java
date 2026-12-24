package com.roomsync;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProductionSettingsTest {
    @Test void requireVerificationAndRejectUnsafeProductionDefaults(){
        var settings=new CloudSettings();
        settings.environment="production";
        settings.jdbc="jdbc:postgresql://localhost/fixture";
        settings.publicUrl="https://example.test";
        settings.mailKey="";
        settings.mailSender="test@example.test";
        settings.secure=true;
        assertThrows(IllegalStateException.class,settings::validate);
        settings.mailKey="fixture-only";
        settings.validate();
        assertTrue(settings.requireEmail);
        settings.demo=true;
        assertThrows(IllegalStateException.class,settings::validate);
        settings.demo=false;
        settings.secure=false;
        assertThrows(IllegalStateException.class,settings::validate);
    }
}
