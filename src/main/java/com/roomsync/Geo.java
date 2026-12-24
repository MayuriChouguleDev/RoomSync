package com.roomsync;

import java.util.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

final class Geo {
    static double coordinate(Object raw,double limit){
        try{
            double value=Double.parseDouble(String.valueOf(raw));
            if(Double.isFinite(value)&&Math.abs(value)<=limit)return value;
        }catch(NumberFormatException ignored){}
        throw DbAccess.error(BAD_REQUEST,"Invalid coordinates");
    }
    static double approximate(Object raw,double limit){
        return Math.round(coordinate(raw,limit)*100)/100.0;
    }
    static double distance(double lat,double lng,double otherLat,double otherLng){
        double a=Math.pow(Math.sin(Math.toRadians(lat-otherLat)/2),2)
            +Math.cos(Math.toRadians(lat))*Math.cos(Math.toRadians(otherLat))
            *Math.pow(Math.sin(Math.toRadians(lng-otherLng)/2),2);
        return 12742000*Math.asin(Math.sqrt(Math.min(1,a)));
    }
    static String within(boolean postgis){
        if(postgis)return """
          AND r.map_lat IS NOT NULL AND ST_DWithin(ST_SetSRID(ST_MakePoint(r.map_lng,r.map_lat),4326)::geography,
          ST_SetSRID(ST_MakePoint(?,?),4326)::geography,?,false)
          """;
        return """
          AND r.map_lat IS NOT NULL AND
          (COS(RADIANS(r.map_lng-?))*COS(RADIANS(r.map_lat))*COS(RADIANS(?))
            +SIN(RADIANS(r.map_lat))*SIN(RADIANS(?))) >= COS(?/6371000.0)
          """;
    }
}
