package com.roomsync;

import java.nio.file.*;
import java.util.*;
import java.io.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.*;
import org.slf4j.LoggerFactory;

interface PhotoObjects {
    String mirror(byte[] jpeg);
    void retire(String key);
}

// Optional private object volume. Database bytes remain the recovery source.
@Component
class MountedPhotos implements PhotoObjects {
    private final Path root;
    private final CloudPhotos cloud;
    private final org.springframework.jdbc.core.JdbcTemplate db;
    MountedPhotos(@Value("${PHOTO_VOLUME:}") String volume, CloudPhotos cloud, org.springframework.jdbc.core.JdbcTemplate db) throws IOException {
        this.db=db;this.cloud=cloud;
        root=volume.isBlank()?null:Path.of(volume).toRealPath();
        if(root!=null&&(!Files.isDirectory(root)||!Files.isWritable(root)))
            throw new IOException("Photo volume unavailable");
    }
    private void remove(String key)throws IOException{
        if(key.matches("s3-[a-f0-9-]{36}[.]jpg"))cloud.remove(key);
        else if(root!=null&&key.matches("[a-f0-9-]{36}[.]jpg")){
            if(!Files.isDirectory(root))throw new IOException("Private photo volume unavailable");
            Files.deleteIfExists(root.resolve(key));
        }
        else throw new IOException("Unknown private media destination");
    }
    public String mirror(byte[] jpeg){
        if(root==null&&!cloud.enabled())return null;
        String key=(cloud.enabled()?"s3-":"")+UUID.randomUUID()+".jpg";
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            public void afterCompletion(int status){
                if(status==STATUS_ROLLED_BACK){
                    try{remove(key);}
                    catch(IOException|RuntimeException ignored){
                        LoggerFactory.getLogger(MountedPhotos.class).warn("media_rollback_failed reconciliation required");
                    }
                }
            }
        });
        try{
            if(cloud.enabled())cloud.write(key,jpeg);
            else{
                Path file=root.resolve(key);
                Files.write(file,jpeg,StandardOpenOption.CREATE_NEW);
                if(!Arrays.equals(jpeg,Files.readAllBytes(file)))throw new IOException("Readback failed");
            }
            return key;
        }catch(IOException|RuntimeException e){throw DbAccess.error(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"Photo storage unavailable");}
    }
    public void retire(String key){
        if(key==null)return;
        db.update("INSERT INTO media_cleanup(object_key) VALUES(?)",key);
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=30000)
    public synchronized void cleanup(){
        long now=System.currentTimeMillis();
        for(String key:db.queryForList("SELECT object_key FROM media_cleanup WHERE retry_at<=? ORDER BY retry_at LIMIT 50",String.class,now)){
            try{
                remove(key);
                db.update("DELETE FROM media_cleanup WHERE object_key=?",key);
            }catch(IOException|RuntimeException ex){
                db.update("UPDATE media_cleanup SET attempts=attempts+1,retry_at=? WHERE object_key=?",now+300000,key);
                LoggerFactory.getLogger(MountedPhotos.class).warn("media_cleanup_failed retry scheduled");
            }
        }
    }
}
