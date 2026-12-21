package com.roomsync;

import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.stereotype.Component;
import org.slf4j.LoggerFactory;

@Component
public class MlClient {
 private final CloudSettings config;private final ObjectMapper json;
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
 public MlClient(CloudSettings config,ObjectMapper json){this.config=config;this.json=json;}
 public Map<Long,Integer> rank(List<Map<String,Object>> profiles){
    if(profiles.isEmpty())return Map.of();
    try{
      List<Map<String,Object>> candidates=new ArrayList<>();
      for(var p:profiles){var result=(MatchEngine.Result)p.get("match");if(result.eligible())candidates.add(Map.of("id",p.get("id"),"factors",result.factors().stream().map(f->Map.of("score",f.score(),"weight",f.weight())).toList()));}
      if(candidates.isEmpty())return Map.of();
      var req=HttpRequest.newBuilder(URI.create(config.mlUrl+"/rank")).timeout(Duration.ofSeconds(3)).header("Content-Type","application/json").header("X-ML-Token",config.mlToken).POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("candidates",candidates)))).build();
      var res=http.send(req,HttpResponse.BodyHandlers.ofString());
      if(res.statusCode()!=200)return Map.of();
      Map<Long,Integer> scores=new HashMap<>();
      for(var x:json.readTree(res.body()).path("ranked")){int score=x.path("score").asInt(-1);if(score>=0&&score<=100)scores.put(x.path("id").asLong(),score);}
      return scores;
    }catch(Exception e){LoggerFactory.getLogger(MlClient.class).debug("Matching service unavailable; using rule-based fallback.");return Map.of();}
 }
}
