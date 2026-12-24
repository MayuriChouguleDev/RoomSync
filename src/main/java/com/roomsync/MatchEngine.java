package com.roomsync;

import java.util.*;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

public final class MatchEngine {
  private MatchEngine(){}
  public record Factor(String label,int score,int weight,String detail){}
  public record Result(int score,boolean eligible,List<Factor> factors,List<String> conflicts,boolean scorable){}
  static final Map<String,List<String>> OPTIONS=Map.ofEntries(
      Map.entry("wake",List.of("Before 7", "7 to 9", "After 9")),
      Map.entry("hours",List.of("Day", "Evening", "Night", "Rotating")),
      Map.entry("remote",List.of("Office", "Hybrid", "Home")),
      Map.entry("chores",List.of("Rota", "As needed", "Paid help")),
      Map.entry("drinking",List.of("Dry home", "Occasional", "Allowed")),
      Map.entry("food",List.of("Separate meals", "Shared meals", "Separate cookware")),
      Map.entry("noise",List.of("Quiet", "Moderate", "Lively")),
      Map.entry("social",List.of("Independent", "Occasional hangouts", "Social household")),
      Map.entry("occupancy",List.of("Private room", "Shared room")),
      Map.entry("expenses",List.of("Equal split", "By usage", "Separate accounts")),
      Map.entry("rules",List.of("Written agreement", "Informal agreement")));
  static final List<String> KEYS=List.of("sleep","clean","smoke","pet","guests","quiet","wake", "hours", "remote", "chores", "drinking", "food", "noise", "social", "occupancy", "expenses", "rules");
  static final Set<String> RULES=new HashSet<>(KEYS);
  static {RULES.addAll(List.of("area","moveIn"));}
  static String value(Map<String,Object> p,String k){
    String v=Objects.toString(p.get(k),"").strip();
    return v.equals("Flexible")?"":v;
  }
  static int number(Map<String,Object> p,String key){
    return p.get(key) instanceof Number n?n.intValue():0;
  }
  static void add(List<Factor> factors,Map<String,Object> a,Map<String,Object> b,String key,
                  String title,int score,int weight,String detail){
    int multiplier=1+(key.equals(a.get("priority"))?1:0)+(key.equals(b.get("priority"))?1:0);
    factors.add(new Factor(title,score,weight*multiplier,detail));
  }
  static boolean pair(String x,String y,String first,String second){
    return (x.equals(first)&&y.equals(second))||(x.equals(second)&&y.equals(first));
  }
  public static Result compare(Map<String,Object> a,Map<String,Object> b){
    List<Factor> factors=new ArrayList<>();
    List<String> conflicts=new ArrayList<>();
    Set<String> hard=new HashSet<>(Arrays.asList((value(a,"mandatory")+","+value(b,"mandatory")).split(",")));
    boolean sameCity=!value(a,"city").isEmpty()&&value(a,"city").equalsIgnoreCase(value(b,"city"));
    if(!sameCity)conflicts.add("Different or missing cities");
    boolean area=!value(a,"area").isEmpty()&&value(a,"area").equalsIgnoreCase(value(b,"area"));
    if(hard.contains("area")&&!area)conflicts.add("Neighbourhood required");
    if(sameCity)add(factors,a,b,"area","Location",area?100:65,20,area?"Same neighbourhood":"Same city, confirm neighbourhood");
    boolean budget=number(a,"minBudget")>0&&number(b,"minBudget")>0&&
      Math.max(number(a,"minBudget"),number(b,"minBudget"))<=Math.min(number(a,"maxBudget"),number(b,"maxBudget"));
    if(!budget)conflicts.add("Budgets do not overlap");
    else add(factors,a,b,"budget","Budget",100,20,"Budgets overlap");
    try{
      long days=Math.abs(ChronoUnit.DAYS.between(LocalDate.parse(value(a,"moveIn")),LocalDate.parse(value(b,"moveIn"))));
      if(days>7&&hard.contains("moveIn"))conflicts.add("Move-in dates more than a week apart");
      add(factors,a,b,"moveIn","Move-in",days<=7?100:days<=30?80:45,15,days+" days apart");
    }catch(java.time.DateTimeException ignored){if(hard.contains("moveIn"))conflicts.add("Missing move-in date");}
    boolean confirmed=!Boolean.FALSE.equals(a.get("confirmed"))&&!Boolean.FALSE.equals(b.get("confirmed"));
    for(String key:KEYS){
      String x=value(a,key),y=value(b,key);
      boolean missing=!confirmed||x.isEmpty()||y.isEmpty();
      if(hard.contains(key)&&(missing||!x.equals(y)))conflicts.add("Required preference: "+key);
      if(missing)continue;
      if(key.equals("smoke")&&pair(x,y,"Smoker","No smoking"))conflicts.add("Smoking is a deal-breaker");
      if(key.equals("pet")&&pair(x,y,"Has a pet","Pet-free required"))conflicts.add("Pet preference is a deal-breaker");
      boolean same=x.equals(y);
      int weight=switch(key){case "sleep","clean"->15;default->5;};
      String label=switch(key){case "hours"->"Work hours";case "remote"->"Work from home";case "quiet"->"Quiet hours";
        case "clean"->"Cleaning";case "wake"->"Wake time";default->Character.toUpperCase(key.charAt(0))+key.substring(1);};
      int score=same?100:0;
      if(!same&&key.equals("sleep")&&!value(a,"quiet").isEmpty()&&value(a,"quiet").equals(value(b,"quiet")))score=85;
      add(factors,a,b,key,label,score,weight,same?"Both prefer "+x:"Discuss "+x+" versus "+y);
    }
    int total=factors.stream().mapToInt(Factor::weight).sum();
    int score=total==0?0:(int)Math.round(factors.stream().mapToInt(f->f.score()*f.weight()).sum()/(double)total);
    boolean scorable=conflicts.isEmpty()&&factors.stream().filter(f->!Set.of("Location","Budget","Move-in").contains(f.label())).count()>=3;
    return new Result(score,conflicts.isEmpty(),factors,conflicts,scorable);
  }
}
