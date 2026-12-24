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
    assertEquals(9, result.factors().size());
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

  @Test void missingAndStrict(){
    var a=base();var b=base();
    b.put("confirmed",false);
    assertFalse(MatchEngine.compare(a,b).scorable());
    a.put("mandatory","hours");
    assertFalse(MatchEngine.compare(b,a).eligible());
    b.put("confirmed",true);
    a.put("hours","Day");b.put("hours","Day");
    assertTrue(MatchEngine.compare(a,b).eligible());
    b.put("hours","Night");
    assertFalse(MatchEngine.compare(a,b).eligible());
  }
  @Test void weightsAndIdentity(){
    var a=base();var b=base();
    b.put("name","Anything");b.put("age",80);
    assertEquals(100,MatchEngine.compare(a,b).score());
    a.put("remote","Office");b.put("remote","Home");
    int before=MatchEngine.compare(a,b).score();
    a.put("priority","remote");
    assertTrue(MatchEngine.compare(a,b).score()<before);
    assertEquals(MatchEngine.compare(a,b),MatchEngine.compare(a,b));
  }
}
