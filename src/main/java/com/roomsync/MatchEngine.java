package com.roomsync;

import java.util.*;

public final class MatchEngine {
  private MatchEngine() {}

  public record Factor(String label, int score, int weight, String detail) {}

  public record Result(int score, boolean eligible, List<Factor> factors, List<String> conflicts) {}

  static String s(Map<String, Object> p, String k) {
    return Objects.toString(p.get(k), "");
  }

  static int n(Map<String, Object> p, String k) {
    return ((Number) p.get(k)).intValue();
  }

  static boolean eq(Map<String, Object> a, Map<String, Object> b, String k) {
    return s(a, k).equalsIgnoreCase(s(b, k));
  }

  public static Result compare(Map<String, Object> a, Map<String, Object> b) {
    List<Factor> f = new ArrayList<>();
    List<String> conflicts = new ArrayList<>();
    boolean city = eq(a, b, "city"), area = eq(a, b, "area");
    boolean budget =
        n(a, "minBudget") <= n(b, "maxBudget") && n(b, "minBudget") <= n(a, "maxBudget");
    if (!city) conflicts.add("Different cities");
    if (!budget) conflicts.add("Budgets do not overlap");
    boolean smokeConflict =
        (s(a, "smoke").equals("No smoking") && s(b, "smoke").equals("Smoker"))
            || (s(b, "smoke").equals("No smoking") && s(a, "smoke").equals("Smoker"));
    boolean petConflict =
        (s(a, "pet").equals("Pet-free required") && s(b, "pet").equals("Has a pet"))
            || (s(b, "pet").equals("Pet-free required") && s(a, "pet").equals("Has a pet"));
    if (smokeConflict) conflicts.add("Smoking is a deal-breaker");
    if (petConflict) conflicts.add("Pet preference is a deal-breaker");
    f.add(
        new Factor(
            "Location",
            city ? (area ? 100 : 65) : 0,
            20,
            area
                ? "Same preferred neighbourhood"
                : city ? "Same city, different areas" : "Different cities"));
    f.add(new Factor("Budget", budget ? 100 : 0, 20, budget ? "Budgets overlap" : "No overlap"));
    String da = s(a, "moveIn"), db = s(b, "moveIn");
    int dateScore = 75;
    try {
      long days =
          Math.abs(
              java.time.temporal.ChronoUnit.DAYS.between(
                  java.time.LocalDate.parse(da), java.time.LocalDate.parse(db)));
      dateScore = days <= 7 ? 100 : days <= 30 ? 80 : 45;
    } catch (Exception ignored) {
    }
    f.add(
        new Factor(
            "Move-in",
            dateScore,
            15,
            dateScore == 100 ? "Similar dates" : "Confirm your move-in dates"));
    f.add(
        new Factor(
            "Cleaning",
            eq(a, b, "clean") ? 100 : 65,
            15,
            eq(a, b, "clean") ? "Similar cleaning routine" : "Discuss upkeep"));
    f.add(
        new Factor(
            "Sleep & noise",
            eq(a, b, "sleep") ? 100 : (eq(a, b, "quiet") ? 85 : 45),
            15,
            eq(a, b, "sleep") ? "Similar sleep schedule" : "Discuss quiet hours"));
    f.add(
        new Factor(
            "Guests",
            eq(a, b, "guests") ? 100 : 60,
            5,
            eq(a, b, "guests") ? "Guest habits align" : "Discuss overnight guests"));
    f.add(
        new Factor(
            "Smoking",
            smokeConflict ? 0 : 100,
            5,
            smokeConflict ? "Incompatible" : "No stated conflict"));
    f.add(
        new Factor(
            "Pets", petConflict ? 0 : 100, 5, petConflict ? "Incompatible" : "No stated conflict"));
    int score = (int) Math.round(f.stream().mapToInt(x -> x.score() * x.weight()).sum() / 100.0);
    return new Result(score, conflicts.isEmpty(), f, conflicts);
  }
}
