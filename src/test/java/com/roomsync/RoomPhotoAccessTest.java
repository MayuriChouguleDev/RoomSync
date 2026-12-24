package com.roomsync;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.server.ResponseStatusException;

class RoomPhotoAccessTest {
    private final SingleConnectionDataSource source = new SingleConnectionDataSource(
        "jdbc:h2:mem:;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE", "sa", "", true);
    private final JdbcTemplate db = new JdbcTemplate(source);
    private final CloudSettings settings = new CloudSettings();
    private final RoomPhotoController controller = new RoomPhotoController(new DbAccess(db, settings),org.mockito.Mockito.mock(PhotoObjects.class));
    private final MockHttpSession session = new MockHttpSession();

    @BeforeEach void setup() {
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V1__existing_schema.sql"),new ClassPathResource("db/migration/V2__tenant_vacancies.sql")).execute(source);
        db.update("INSERT INTO accounts(id,email,password_hash,profile_complete) VALUES(1,'host','x',TRUE),(2,'peer','x',TRUE)");
        db.update("INSERT INTO rooms(id,owner_id,title,area,city,rent,deposit,available,type,description,image) VALUES(7,1,'A','B','C',10000,0,'2027-01-01','Private room','D','E')");
        db.update("INSERT INTO room_photos(room_id,position_no,photo) VALUES(7,0,?)",new byte[]{42});
        session.setAttribute("uid",2L);
        session.setAttribute("epoch",0);
    }

    @AfterEach void close() { source.destroy(); }

    private void hidden() {
        assertEquals(404, assertThrows(ResponseStatusException.class,
            () -> controller.photo(7,session,0)).getStatusCode().value());
    }

    @Test void incompleteHostCanStillReviewOwnPhoto() {
        assertArrayEquals(new byte[]{42},controller.photo(7,session,0).getBody());
        db.update("UPDATE accounts SET profile_complete=FALSE WHERE id=1");
        hidden();
        session.setAttribute("uid",1L);
        assertEquals("no-store",controller.photo(7,session,0).getHeaders().getCacheControl());
    }

    @Test void demoBoundary() {
        settings.demo=true;
        db.update("UPDATE accounts SET guest=TRUE WHERE id=2");
        hidden();
        db.update("UPDATE accounts SET sample=TRUE WHERE id=1");
        assertArrayEquals(new byte[]{42},controller.photo(7,session,0).getBody());
    }

    @Test void blockedInEitherDirection() {
        db.update("INSERT INTO blocks(user_id,target_id) VALUES(1,2)");
        hidden();
        db.update("UPDATE blocks SET user_id=2,target_id=1");
        hidden();
    }

    @Test void pendingPhotoRequiresModerationAccess() {
        db.update("UPDATE rooms SET review_state='PENDING'");
        hidden();
        db.update("UPDATE accounts SET role='ADMIN' WHERE id=2");
        assertArrayEquals(new byte[]{42},controller.photo(7,session,0).getBody());
    }
}
