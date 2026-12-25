package com.roomsync;

import java.time.Duration;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.EnvironmentVariableCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Component
class CloudPhotos {
    private final String bucket;
    private final S3Client client;

    CloudPhotos(@Value("${PHOTO_S3_BUCKET:}") String bucket,
                @Value("${PHOTO_S3_REGION:}") String region,
                @Value("${PHOTO_VOLUME:}") String volume){
        this.bucket=bucket;
        if(bucket.isBlank()){client=null;return;}
        if(!volume.isBlank()||region.isBlank()||!bucket.matches("[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]"))
            throw new IllegalStateException("Configure one private media destination and its region");
        var credentials=EnvironmentVariableCredentialsProvider.create();
        credentials.resolveCredentials();
        client=S3Client.builder().region(Region.of(region)).credentialsProvider(credentials)
            .httpClientBuilder(UrlConnectionHttpClient.builder())
            .overrideConfiguration(c->c.apiCallTimeout(Duration.ofSeconds(15)).apiCallAttemptTimeout(Duration.ofSeconds(6)))
            .build();
    }

    boolean enabled(){return client!=null;}
    void write(String key,byte[] data){
        client.putObject(b->b.bucket(bucket).key("rooms/"+key).contentType("image/jpeg")
            .ifNoneMatch("*"),RequestBody.fromBytes(data));
        var stored=client.getObjectAsBytes(b->b.bucket(bucket).key("rooms/"+key)).asByteArray();
        if(!Arrays.equals(stored,data))throw new IllegalStateException("Image readback mismatch");
    }
    void remove(String key){
        if(client==null)throw new IllegalStateException("Photo bucket unavailable");
        client.deleteObject(b->b.bucket(bucket).key("rooms/"+key));
    }
    @jakarta.annotation.PreDestroy void shutdown(){if(client!=null)client.close();}
}
