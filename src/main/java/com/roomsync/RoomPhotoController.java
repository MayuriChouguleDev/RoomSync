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
 public RoomPhotoController(DbAccess a){this.a=a;}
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
 @PostMapping(value="/{id}/photo", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)@Transactional public Map<String,Object> upload(@PathVariable long id,@RequestParam("photo") MultipartFile file,HttpServletRequest r){a.csrf(r);long uid=a.id(r.getSession());a.verified(uid);var room=a.first("SELECT owner_id FROM rooms WHERE id=? FOR UPDATE",id);if(owner(room)!=uid)throw DbAccess.error(HttpStatus.NOT_FOUND,"Room not found");byte[] bytes=sanitize(file);if(a.db.update("UPDATE room_images SET photo=?,uploaded_at=CURRENT_TIMESTAMP WHERE room_id=?",bytes,id)==0)a.db.update("INSERT INTO room_images(room_id,photo) VALUES(?,?)",id,bytes);boolean guest=Boolean.TRUE.equals(a.first("SELECT guest FROM accounts WHERE id=?",uid).get("guest"));a.db.update("UPDATE rooms SET image=?,review_state=?,review_note='' WHERE id=?","/api/rooms/"+id+"/photo",guest?"APPROVED":"PENDING",id);return Map.of("ok",true,"image","/api/rooms/"+id+"/photo");}
 @GetMapping("/{id}/photo")public ResponseEntity<byte[]> photo(@PathVariable long id,HttpSession session){long uid=a.id(session);var room=a.first("SELECT r.owner_id,r.active,r.review_state,a.state,a.sample,a.guest FROM rooms r JOIN accounts a ON a.id=r.owner_id WHERE r.id=?",id);var viewer=a.first("SELECT role,guest FROM accounts WHERE id=?",uid);boolean admin="ADMIN".equals(viewer.get("role"));if(owner(room)!=uid&&!admin&&(!Boolean.TRUE.equals(room.get("active"))||!"ACTIVE".equals(room.get("state"))||!"APPROVED".equals(room.get("reviewState"))||Boolean.TRUE.equals(room.get("guest"))||!Objects.equals(room.get("sample"),viewer.get("guest"))||a.db.queryForObject("SELECT COUNT(*) FROM blocks WHERE (user_id=? AND target_id=?) OR (user_id=? AND target_id=?)",Integer.class,uid,owner(room),owner(room),uid)>0))throw DbAccess.error(HttpStatus.NOT_FOUND,"Photo not found");byte[] bytes=a.db.queryForObject("SELECT photo FROM room_images WHERE room_id=?",byte[].class,id);return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore()).body(bytes);}
}
