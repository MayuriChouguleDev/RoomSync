package com.roomsync;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@org.springframework.scheduling.annotation.EnableScheduling
@SpringBootApplication
@Import({ApiController.class, ApiErrors.class})
public class RoomSyncApplication {
  public static void main(String[] args) {
    SpringApplication.run(RoomSyncApplication.class, args);
  }
}
