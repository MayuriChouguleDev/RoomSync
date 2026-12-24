-- psql only. Never use the application database.
DO $$ BEGIN IF current_database()<>'rs_check' OR current_user<>'rs_test' THEN
 RAISE EXCEPTION 'Run only in the disposable fixture'; END IF; END $$;
BEGIN;
INSERT INTO accounts(id,email,password_hash,profile_complete)
 SELECT -i,i||'@bench.invalid','disabled',true FROM generate_series(1,10000) i;
INSERT INTO profiles(id,name,age,occupation,city,area,min_budget,max_budget,move_in,sleep,clean,smoke,pet,guests,quiet,bio,avatar,looking)
 SELECT -i,'Person',24,'Student','Pune','Area '||(i%100),10000,15000,'2027-02-01','Flexible','Flexible','No smoking','Pet-friendly','Rarely host','Flexible','','P','Find a room' FROM generate_series(1,10000) i;
INSERT INTO rooms(id,owner_id,title,area,city,rent,deposit,available,type,description,image)
 SELECT -i,-i,'Flat','Area '||(i%100),'Pune',10000+i,0,'2027-02-01','Private room','Test','' FROM generate_series(1,10000) i;
INSERT INTO connections(id,sender,receiver,status) VALUES(-1,-1,-2,'ACCEPTED');
INSERT INTO messages(id,connection_id,sender,body) SELECT -i,-1,-1,'test' FROM generate_series(1,50000) i;
ANALYZE messages;
ANALYZE profiles;
ANALYZE rooms;
EXPLAIN (ANALYZE,BUFFERS) SELECT id,body FROM messages WHERE connection_id=-1 AND id < -25000 ORDER BY id DESC LIMIT 50;
EXPLAIN (ANALYZE,BUFFERS) SELECT id,rent FROM rooms WHERE active AND review_state='APPROVED' AND rent<=11000 ORDER BY id DESC LIMIT 250;
EXPLAIN (ANALYZE,BUFFERS) SELECT id FROM profiles WHERE discoverable AND lower(area)='area 40' AND min_budget<=12000 LIMIT 500;
ROLLBACK;
