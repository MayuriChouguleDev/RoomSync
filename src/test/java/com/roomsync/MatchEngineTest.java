package com.roomsync;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class MatchEngineTest {
  private Map<String, Object> base() {
    return new HashMap<>(
        Map.ofEntries(
            Map.entry("city", "Bengaluru"),
            Map.entry("area", "Koramangala"),
            Map.entry("minBudget", 15000),
            Map.entry("maxBudget", 20000),
            Map.entry("moveIn", "2027-01-01"),
            Map.entry("sleep", "Early bird"),
            Map.entry("clean", "Daily tidy"),
            Map.entry("smoke", "No smoking"),
            Map.entry("pet", "Pet-friendly"),
            Map.entry("guests", "Occasional guests"),
            Map.entry("quiet", "Quiet after 10 PM")));
  }

  @Test
  void identicalProfiles() {
    var result = MatchEngine.compare(base(), base());
    assertEquals(100, result.score());
    assertTrue(result.eligible());
    assertEquals(8, result.factors().size());
  }

  @Test
  void smokingConflict() {
    var other = base();
    other.put("smoke", "Smoker");
    var result = MatchEngine.compare(base(), other);
    assertFalse(result.eligible());
    assertTrue(result.conflicts().contains("Smoking is a deal-breaker"));
  }

  @Test
  void mismatchBudget() {
    var other = base();
    other.put("minBudget", 25000);
    other.put("maxBudget", 30000);
    assertFalse(MatchEngine.compare(base(), other).eligible());
  }

  @Test
  void differentSleepButQuiet() {
    var other = base();
    other.put("sleep", "Night owl");
    assertTrue(MatchEngine.compare(base(), other).eligible());
    assertEquals(98, MatchEngine.compare(base(), other).score());
  }
}
