-- Install PostGIS on the database before migration to enable indexed search.
DO $$
BEGIN
 IF EXISTS (SELECT 1 FROM pg_extension WHERE extname='postgis') THEN
  CREATE INDEX rooms_nearby ON rooms USING gist ((ST_SetSRID(ST_MakePoint(map_lng,map_lat),4326)::geography)) WHERE map_lat IS NOT NULL;
 END IF;
END $$;
