package com.roomsync;
import jakarta.servlet.http.*;
import java.io.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.*;
import org.springframework.transaction.annotation.Transactional;

@RestController @RequestMapping("/api/rooms")
public class RoomPhotoController{
 private final DbAccess a;
 private final PhotoObjects objects;
 public RoomPhotoController(DbAccess a,PhotoObjects objects){this.a=a;this.objects=objects;}
 private long owner(Map<String,Object> r){return ((Number)r.get("ownerId")).longValue();}
 private byte[] sanitize(MultipartFile file){
   if(file.isEmpty()||file.getSize()>2_000_000)throw DbAccess.error(HttpStatus.BAD_REQUEST,"Choose a JPEG or PNG photo under 2 MB");
   try(ImageInputStream in=ImageIO.createImageInputStream(file.getInputStream())){
      var readers=ImageIO.getImageReaders(in);if(!readers.hasNext())throw new IOException("Invalid image");
      var reader=readers.next();BufferedImage src;try{String format=reader.getFormatName();if(!format.equalsIgnoreCase("JPEG")&&!format.equalsIgnoreCase("PNG"))throw new IOException("Invalid type");reader.setInput(in,true,true);
      long pixels=(long)reader.getWidth(0)*reader.getHeight(0);if(pixels>20_000_000||pixels<100)throw new IOException("Invalid dimensions");src=reader.read(0);}finally{reader.dispose();}
      double ratio=Math.min(1.0,1400.0/Math.max(src.getWidth(),src.getHeight()));int w=Math.max(1,(int)(src.getWidth()*ratio)),h=Math.max(1,(int)(src.getHeight()*ratio));
      BufferedImage clean=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);Graphics2D g=clean.createGraphics();g.setColor(Color.WHITE);g.fillRect(0,0,w,h);g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);g.drawImage(src,0,0,w,h,null);g.dispose();ByteArrayOutputStream out=new ByteArrayOutputStream();ImageIO.write(clean,"jpeg",out);return out.toByteArray();
   }catch(Exception e){throw DbAccess.error(HttpStatus.BAD_REQUEST,"Could not read a valid JPEG or PNG image");}
 }
 @PostMapping(value="/{id}/photo", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
 @Transactional
 public Map<String,Object> upload(@PathVariable long id,@RequestParam("photo") MultipartFile[] files,HttpServletRequest r){
   if(files.length<1||files.length>8)throw DbAccess.error(HttpStatus.BAD_REQUEST,"Choose one to eight photos");
   return replace(id,files,r);
 }

 @DeleteMapping("/{id}/photo")
 @Transactional
 public Map<String,Object> clear(@PathVariable long id,HttpServletRequest r){
   return replace(id,new MultipartFile[0],r);
 }

 private Map<String,Object> replace(long id,MultipartFile[] files,HttpServletRequest r){
   a.csrf(r);
   long uid=a.id(r.getSession());
   a.first("SELECT id FROM rooms WHERE id=? AND owner_id=? AND vacancy_state<>'DELETED' FOR UPDATE",id,uid);
   a.db.queryForList("SELECT object_key FROM room_photos WHERE room_id=? AND object_key IS NOT NULL",String.class,id).forEach(objects::retire);
   a.db.update("DELETE FROM room_photos WHERE room_id=?",id);
   for(int i=0;i<files.length;i++){
     byte[] bytes=sanitize(files[i]);
     a.db.update("INSERT INTO room_photos(room_id,position_no,photo,object_key) VALUES(?,?,?,?)",id,i,bytes,objects.mirror(bytes));
   }
   String image=files.length==0?"/images/room3.jpg":"/api/rooms/"+id+"/photo";
   a.db.update("UPDATE rooms SET image=?,verified=FALSE,review_state=?,review_note='' WHERE id=?",
       image,a.settings.demo?"APPROVED":"PENDING",id);
   a.db.update("UPDATE visits SET address=NULL,revision=revision+1 WHERE room_id=? AND address IS NOT NULL",id);
   return Map.of("image",image,"photoCount",files.length);
 }

 @GetMapping("/{id}/photo")
 public ResponseEntity<byte[]> photo(@PathVariable long id, HttpSession session, @RequestParam(defaultValue="0") int position) {
   long uid = a.id(session);
   var photos = a.db.queryForList("""
       SELECT i.photo FROM room_photos i
       JOIN rooms r ON r.id=i.room_id
       JOIN accounts host ON host.id=r.owner_id
       JOIN accounts viewer ON viewer.id=?
       WHERE r.id=? AND i.position_no=? AND r.vacancy_state<>'DELETED' AND (viewer.id=r.owner_id OR viewer.role='ADMIN' OR (
         r.active AND r.review_state='APPROVED' AND host.state='ACTIVE'
         AND (host.email_verified OR NOT ?) AND host.role='USER' AND host.profile_complete AND NOT host.guest AND host.sample=viewer.guest
         AND NOT EXISTS (
           SELECT 1 FROM blocks b
           WHERE (b.user_id=viewer.id AND b.target_id=r.owner_id)
              OR (b.user_id=r.owner_id AND b.target_id=viewer.id)
         )
       ))
       """, byte[].class, uid, id, position, a.settings.requireEmail);
   if (photos.isEmpty()) throw DbAccess.error(HttpStatus.NOT_FOUND, "Photo not found");
   return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG)
       .cacheControl(CacheControl.noStore()).body(photos.get(0));
 }
}