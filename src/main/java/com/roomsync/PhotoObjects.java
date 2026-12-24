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
    MountedPhotos(@Value("${PHOTO_VOLUME:}") String volume) throws IOException {
        root=volume.isBlank()?null:Path.of(volume).toRealPath();
        if(root!=null&&(!Files.isDirectory(root)||!Files.isWritable(root)))
            throw new IOException("Photo volume unavailable");
    }
    private void remove(String key){
        if(root==null||key==null||!key.matches("[a-f0-9-]{36}[.]jpg"))return;
        try{Files.deleteIfExists(root.resolve(key));}
        catch(IOException e){LoggerFactory.getLogger(MountedPhotos.class).warn("Private photo cleanup requires reconciliation");}
    }
    public String mirror(byte[] jpeg){
        if(root==null)return null;
        String key=UUID.randomUUID()+".jpg";
        Path file=root.resolve(key);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            public void afterCompletion(int status){if(status==STATUS_ROLLED_BACK)remove(key);}
        });
        try{
            Files.write(file,jpeg,StandardOpenOption.CREATE_NEW);
            if(!Arrays.equals(jpeg,Files.readAllBytes(file)))throw new IOException("Readback failed");
            return key;
        }catch(IOException e){throw DbAccess.error(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"Photo storage unavailable");}
    }
    public void retire(String key){
        if(key==null)return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            public void afterCommit(){remove(key);}
        });
    }
}
