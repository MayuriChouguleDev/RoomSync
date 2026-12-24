package com.roomsync;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.*;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class ApiController {
  private final JdbcTemplate db;
  private final CloudSettings config;
  private final DbAccess access;
  private final InboxSocket inbox;
  private final EmailService emailService;
  private final BillingService billing;
  private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);

  public ApiController(JdbcTemplate db, CloudSettings config, DbAccess access, InboxSocket inbox, EmailService emailService, BillingService billing) {
    this.db=db; this.config=config;this.access=access;this.inbox=inbox;this.emailService=emailService;this.billing=billing;
  }

  private static ResponseStatusException err(HttpStatus s, String m) {
    return new ResponseStatusException(s, m);
  }

  private static final Set<String> SLEEP = Set.of("Early bird", "Night owl", "Flexible");
  private static final Set<String> CLEAN = Set.of("Daily tidy", "Weekly clean", "Flexible");
  private static final Set<String> SMOKE = Set.of("No smoking", "Smoker", "Smoking outside OK");
  private static final Set<String> PET = Set.of("Pet-friendly", "Has a pet", "Pet-free required");
  private static final Set<String> GUEST =
      Set.of("Occasional guests", "Frequent guests", "Rarely host");
  private static final Set<String> QUIET =
      Set.of("Quiet after 10 PM", "Quiet after midnight", "Flexible");
  private static final Set<String> LOOK =
      Set.of("Find a flatmate", "Find a room", "Have a spare room");

  private Map<String, Object> row(Map<String, Object> r) {
    Map<String, Object> o = new LinkedHashMap<>();
    r.forEach(
        (k, v) -> {
          String[] a = k.toLowerCase(Locale.ROOT).split("_");
          String key = a[0];
          for (int i = 1; i < a.length; i++)
            key += Character.toUpperCase(a[i].charAt(0)) + a[i].substring(1);
          o.put(key, v instanceof java.sql.Clob ? clob(v) : v);
        });
    return o;
  }

  private String clob(Object c) {
    try {
      return ((java.sql.Clob) c).getSubString(1, (int) ((java.sql.Clob) c).length());
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private List<Map<String, Object>> rows(String query, Object... args) {
    return db.queryForList(query, args).stream().map(this::row).toList();
  }

  private Map<String, Object> first(String query, Object... args) {
    return rows(query, args).stream()
        .findFirst()
        .orElseThrow(() -> err(HttpStatus.NOT_FOUND, "Not found"));
  }

  private long insert(String sql, Object... args) {
    var key = new GeneratedKeyHolder();
    db.update(
        c -> {
          var ps = c.prepareStatement(sql, new String[] {"id"});
          for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
          return ps;
        },
        key);
    return Objects.requireNonNull(key.getKey()).longValue();
  }

  private long id(HttpSession s) {return access.id(s);}
  private void csrf(HttpServletRequest req){access.csrf(req);}
  private void ready(long uid){if(!Boolean.TRUE.equals(profile(uid).get("profileComplete")))throw err(HttpStatus.FORBIDDEN,"Complete your profile before connecting or listing a room.");}
  private String text(Map<String, Object> m, String k, String fallback, int max) {
    Object v = m.get(k);
    String t = v == null ? fallback : v.toString().strip();
    if (t.length() > max) throw err(HttpStatus.BAD_REQUEST, k + " is too long");
    return t;
  }

  private String required(Map<String, Object> m, String k, int max) {
    String s = text(m, k, "", max);
    if (s.isBlank()) throw err(HttpStatus.BAD_REQUEST, k + " is required");
    return s;
  }

  private int num(Map<String, Object> m, String k, int fallback, int min, int max) {
    try {
      int v = Integer.parseInt(Objects.toString(m.getOrDefault(k, fallback)));
      if (v < min || v > max) throw new Exception();
      return v;
    } catch (Exception e) {
      throw err(HttpStatus.BAD_REQUEST, k + " is out of range");
    }
  }

  private String choice(Map<String, Object> m, String k, String fallback, Set<String> set) {
    String v = text(m, k, fallback, 60);
    if (!set.contains(v)) throw err(HttpStatus.BAD_REQUEST, "Invalid " + k);
    return v;
  }

  private String date(Map<String, Object> m, String k, String fallback) {
    String v = text(m, k, fallback, 10);
    try {
      LocalDate.parse(v);
      return v;
    } catch (Exception e) {
      throw err(HttpStatus.BAD_REQUEST, "Use a valid date");
    }
  }

  private Map<String, Object> profile(long uid) {
    return first(
        "SELECT p.*,a.sample,a.guest,a.role,a.state,a.email_verified,a.profile_complete,a.profile_review FROM profiles p JOIN accounts a ON p.id=a.id WHERE p.id=?",
        uid);
  }

  private long addAccount(String email, String password, boolean sample, boolean guest) {
    return insert(
        "INSERT INTO accounts(email,password_hash,sample,guest) VALUES(?,?,?,?)",
        email,
        encoder.encode(password),
        sample,
        guest);
  }

  private void addProfile(
      long uid,
      String name,
      int age,
      String occupation,
      String area,
      int min,
      int max,
      String sleep,
      String clean,
      String smoke,
      String pet,
      String guests,
      String quiet,
      String bio,
      String avatar,
      boolean verified,
      String looking,
      int days) {
    db.update(
        "INSERT INTO profiles(id,name,age,occupation,city,area,min_budget,max_budget,move_in,sleep,clean,smoke,pet,guests,quiet,bio,avatar,verified,looking) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
        uid,
        name,
        age,
        occupation,
        "Bengaluru",
        area,
        min,
        max,
        LocalDate.now().plusDays(days).toString(),
        sleep,
        clean,
        smoke,
        pet,
        guests,
        quiet,
        bio,
        avatar,
        verified,
        looking);
  }

  @PostConstruct
  @Transactional
  public void seed() {
    if(config.demo && db.queryForObject("SELECT COUNT(*) FROM accounts WHERE guest=FALSE AND sample=FALSE",Long.class)>0)
      throw new IllegalStateException("Demo requires a separate database");
    if(!config.adminEmail.isBlank()||!config.adminPassword.isBlank()){
      if(config.adminEmail.isBlank()||config.adminPassword.length()<12||config.adminPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)throw new IllegalStateException("Set ADMIN_EMAIL and a strong ADMIN_PASSWORD (12+ characters)");
      String mail=config.adminEmail.toLowerCase(Locale.ROOT).strip();
      var existing=rows("SELECT id,role FROM accounts WHERE email=?",mail);
      if(existing.isEmpty()){
        long admin=addAccount(mail,config.adminPassword,false,false);
        addProfile(admin,"RoomSync Admin",25,"Administrator","Koramangala",15000,20000,"Flexible","Flexible","No smoking","Pet-friendly","Rarely host","Flexible","","AD",false,"Find a flatmate",14);
        db.update("UPDATE accounts SET role='ADMIN',email_verified=TRUE,profile_complete=TRUE WHERE id=?",admin);
      }else if(!"ADMIN".equals(existing.getFirst().get("role")))throw new IllegalStateException("Configured admin email belongs to an existing non-admin account");
    }
    if(!config.demo)return;
    if (db.queryForObject("SELECT COUNT(*) FROM accounts WHERE sample=TRUE", Integer.class) > 0){db.update("UPDATE accounts SET profile_complete=TRUE,email_verified=TRUE WHERE sample=TRUE");return;}
    long a = addAccount("isha@sample.roomsync", UUID.randomUUID().toString(), true, false);
    addProfile(
        a,
        "Isha Mehta",
        24,
        "Product designer",
        "Koramangala",
        15000,
        20000,
        "Early bird",
        "Daily tidy",
        "No smoking",
        "Pet-friendly",
        "Occasional guests",
        "Quiet after 10 PM",
        "Love a calm, sunny home. Usually working from the office, cooking on weekends and up for"
            + " the occasional movie night.",
        "IM",
        false,
        "Have a spare room",
        9);
    long b = addAccount("arjun@sample.roomsync", UUID.randomUUID().toString(), true, false);
    addProfile(
        b,
        "Arjun Rao",
        25,
        "Software engineer",
        "HSR Layout",
        14000,
        19000,
        "Night owl",
        "Daily tidy",
        "No smoking",
        "Pet-friendly",
        "Occasional guests",
        "Quiet after 10 PM",
        "Techie, coffee person and weekend cyclist. Respectful of shared spaces and happy to set"
            + " expectations early.",
        "AR",
        false,
        "Find a flatmate",
        12);
    long c = addAccount("priya@sample.roomsync", UUID.randomUUID().toString(), true, false);
    addProfile(
        c,
        "Priya Nair",
        23,
        "Marketing associate",
        "Koramangala",
        16000,
        22000,
        "Flexible",
        "Weekly clean",
        "No smoking",
        "Has a pet",
        "Rarely host",
        "Quiet after 10 PM",
        "New to Bangalore. I have a friendly rescue dog and love a cozy, uncluttered place.",
        "PN",
        false,
        "Find a room",
        15);
    long d = addAccount("rohan@sample.roomsync", UUID.randomUUID().toString(), true, false);
    addProfile(
        d,
        "Rohan Kulkarni",
        26,
        "Data analyst",
        "Indiranagar",
        16000,
        23000,
        "Night owl",
        "Weekly clean",
        "Smoking outside OK",
        "Pet-friendly",
        "Frequent guests",
        "Quiet after midnight",
        "WFH a few days a week. Big on music, good food and clear bills.",
        "RK",
        false,
        "Find a flatmate",
        23);
    long e = addAccount("neha@sample.roomsync", UUID.randomUUID().toString(), true, false);
    addProfile(
        e,
        "Neha Sharma",
        24,
        "UX researcher",
        "Koramangala",
        15000,
        19000,
        "Early bird",
        "Daily tidy",
        "No smoking",
        "Pet-friendly",
        "Occasional guests",
        "Quiet after 10 PM",
        "Looking for a peaceful place to recharge after work. I enjoy plants, books and weekend"
            + " brunch.",
        "NS",
        false,
        "Have a spare room",
        11);
    long f = addAccount("kabir@sample.roomsync", UUID.randomUUID().toString(), true, false);
    addProfile(
        f,
        "Kabir Sethi",
        24,
        "Graduate student",
        "Koramangala",
        14000,
        20000,
        "Night owl",
        "Flexible",
        "Smoker",
        "Pet-friendly",
        "Frequent guests",
        "Flexible",
        "Social, outgoing and relaxed. I like hosting friends and late-night gaming.",
        "KS",
        false,
        "Find a room",
        19);
    addRoom(
        a,
        "Sunlit private room in a 2BHK",
        "Koramangala",
        18500,
        45000,
        "Private room",
        "Bright room in a shared home, with a balcony, kitchen and comfortable common living area."
            + " Example listing for the demo.",
        "/images/room1.jpg",
        9);
    addRoom(
        e,
        "Cozy room in a plant-filled apartment",
        "Koramangala",
        16900,
        40000,
        "Private room",
        "A quiet residential street, warm living space and access to a shared kitchen. Example"
            + " listing for the demo.",
        "/images/room2.jpg",
        11);
    addRoom(
        b,
        "Furnished room near tech parks",
        "HSR Layout",
        15000,
        35000,
        "Private room",
        "Furnished bedroom and shared common areas, close to local shops and cafes. Example listing"
            + " for the demo.",
        "/images/room3.jpg",
        15);
    db.update("UPDATE accounts SET profile_complete=TRUE,email_verified=TRUE WHERE sample=TRUE");
  }

  private void addRoom(
      long owner,
      String title,
      String area,
      int rent,
      int deposit,
      String type,
      String desc,
      String image,
      int days) {
    db.update(
        "INSERT INTO"
            + " rooms(owner_id,title,area,city,rent,deposit,available,type,description,image,verified)"
            + " VALUES (?,?,?,?,?,?,?,?,?,?,FALSE)",
        owner,
        title,
        area,
        "Bengaluru",
        rent,
        deposit,
        LocalDate.now().plusDays(days).toString(),
        type,
        desc,
        image);
  }

  private Map<String, Object> signedIn(HttpServletRequest req, long uid) {
    if(req.getSession(false)!=null)req.getSession(false).invalidate();
    HttpSession ss = req.getSession(true);
    ss.setAttribute("uid", uid);
    ss.setAttribute("epoch",first("SELECT session_epoch FROM accounts WHERE id=?",uid).get("sessionEpoch"));
    ss.setAttribute("csrf", UUID.randomUUID().toString());
    return Map.of("profile", profile(uid), "csrf", ss.getAttribute("csrf"));
  }

  @GetMapping("/me")
  public Map<String, Object> me(HttpSession s) {
    return Map.of("profile", profile(access.sessionUser(s)), "csrf", s.getAttribute("csrf"));
  }

  @PostMapping("/auth/demo")
  @Transactional
  public Map<String, Object> demo(HttpServletRequest r) {
    if(!config.demo)throw err(HttpStatus.NOT_FOUND,"Demo is disabled");
    long uid =
        addAccount(
            "guest-" + UUID.randomUUID() + "@demo.invalid",
            UUID.randomUUID().toString(),
            false,
            true);
    addProfile(
        uid,
        "Ananya",
        23,
        "Software professional",
        "Koramangala",
        15000,
        20000,
        "Early bird",
        "Daily tidy",
        "No smoking",
        "Pet-friendly",
        "Occasional guests",
        "Quiet after 10 PM",
        "New to the city. Looking for a calm space and respectful flatmates.",
        "AN",
        false,
        "Find a flatmate",
        10);
    db.update("UPDATE accounts SET profile_complete=TRUE,email_verified=TRUE WHERE id=?",uid);
    long sample =
        ((Number)
                first(
                        "SELECT id FROM profiles WHERE name='Isha Mehta' AND id IN (SELECT id FROM accounts WHERE sample=TRUE) ORDER BY id FETCH FIRST 1"
                            + " ROW ONLY")
                    .get("id"))
            .longValue();
    long conn =
        insert(
            "INSERT INTO connections(sender,receiver,status) VALUES(?,?,'ACCEPTED')", sample, uid);
    db.update(
        "INSERT INTO messages(connection_id,sender,body) VALUES(?,?,?)",
        conn,
        sample,
        "Hi! I have a room available in Koramangala. Happy to talk through our living preferences."
            + " (Sample message)");
    return signedIn(r, uid);
  }

  @PostMapping("/auth/register")
  @Transactional
  public Map<String, Object> register(@RequestBody Map<String, Object> m, HttpServletRequest r) {
    if(config.requireEmail&&!config.mailReady())throw err(HttpStatus.SERVICE_UNAVAILABLE,"Registration is temporarily unavailable");
    if(!Boolean.TRUE.equals(m.get("acceptTerms")))throw err(HttpStatus.BAD_REQUEST,"Accept the terms and privacy notice to register");
    String email = required(m, "email", 180).toLowerCase(Locale.ROOT),
        pass = DbAccess.password(m),
        name = required(m, "name", 100);
    if (!Pattern.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", email) || pass.length() < 8)
      throw err(HttpStatus.BAD_REQUEST, "Use a valid email and a password of 8+ characters");
    try {
      long uid = addAccount(email, pass, false, false);
      addProfile(
          uid,
          name,
          18,
          "New member",
          "Koramangala",
          15000,
          20000,
          "Flexible",
          "Flexible",
          "No smoking",
          "Pet-friendly",
          "Occasional guests",
          "Flexible",
          "",
          name.substring(0, Math.min(2, name.length())).toUpperCase(),
          false,
          "Find a flatmate",
          14);
      db.update("UPDATE accounts SET terms_accepted_at=CURRENT_TIMESTAMP WHERE id=?",uid);
      emailService.issue(uid,email,"VERIFY");
      return signedIn(r, uid);
    } catch (DuplicateKeyException e) {
      throw err(HttpStatus.CONFLICT, "That email is already registered");
    }
  }

  private final String unavailablePassword=encoder.encode(UUID.randomUUID().toString());

  @PostMapping("/auth/login") @Transactional
  public Map<String, Object> login(@RequestBody Map<String, Object> m, HttpServletRequest r) {
    String email = required(m, "email", 180).toLowerCase(Locale.ROOT),
        pass = DbAccess.password(m);
    var a =
        rows(
            "SELECT id,password_hash FROM accounts WHERE email=? AND sample=FALSE AND guest=FALSE AND state='ACTIVE' FOR UPDATE",
            email);
    if (!encoder.matches(pass, a.isEmpty()?unavailablePassword:(String)a.getFirst().get("passwordHash")) || a.isEmpty())
      throw err(HttpStatus.UNAUTHORIZED, "Incorrect email or password");
    return signedIn(r, ((Number) a.getFirst().get("id")).longValue());
  }

  @PostMapping("/auth/logout")
  public Map<String, Object> logout(HttpServletRequest r) {
    csrf(r);
    r.getSession().invalidate();
    return Map.of("ok", true);
  }

  @PutMapping("/profile") @Transactional
  public Map<String, Object> updateProfile(
      @RequestBody Map<String, Object> m, HttpServletRequest r) {
    long uid = id(r.getSession());
    csrf(r);
    var p = profile(uid);
    String name = text(m, "name", (String) p.get("name"), 100);
    if (name.isBlank()) throw err(HttpStatus.BAD_REQUEST, "Name is required");
    int min = num(m, "minBudget", (Integer) p.get("minBudget"), 1000, 200000),
        max = num(m, "maxBudget", (Integer) p.get("maxBudget"), min, 200000);
    db.update(
        "UPDATE profiles SET"
            + " name=?,age=?,occupation=?,city=?,area=?,min_budget=?,max_budget=?,move_in=?,sleep=?,clean=?,smoke=?,pet=?,guests=?,quiet=?,bio=?,looking=?,avatar=?"
            + " WHERE id=?",
        name,
        num(m, "age", (Integer) p.get("age"), 18, 100),
        text(m, "occupation", (String) p.get("occupation"), 100),
        text(m, "city", (String) p.get("city"), 80),
        text(m, "area", (String) p.get("area"), 100),
        min,
        max,
        date(m, "moveIn", (String) p.get("moveIn")),
        choice(m, "sleep", (String) p.get("sleep"), SLEEP),
        choice(m, "clean", (String) p.get("clean"), CLEAN),
        choice(m, "smoke", (String) p.get("smoke"), SMOKE),
        choice(m, "pet", (String) p.get("pet"), PET),
        choice(m, "guests", (String) p.get("guests"), GUEST),
        choice(m, "quiet", (String) p.get("quiet"), QUIET),
        text(m, "bio", (String) p.get("bio"), 1000),
        choice(m, "looking", (String) p.get("looking"), LOOK),
        name.substring(0, Math.min(2, name.length())).toUpperCase(),
        uid);
    if(m.containsKey("discoverable"))
      db.update("UPDATE profiles SET discoverable=? WHERE id=?",Boolean.TRUE.equals(m.get("discoverable")),uid);
    List<String> updates=new ArrayList<>();
    List<Object> values=new ArrayList<>();
    for(var option:MatchEngine.OPTIONS.entrySet()){
      String key=option.getKey();
      String value=text(m,key,(String)p.get(key),40);
      if(!value.isEmpty()&&!option.getValue().contains(value))throw err(HttpStatus.BAD_REQUEST,"Invalid "+key);
      updates.add(key+"=?");values.add(value);
    }
    String mandatory=m.containsKey("mandatory")?selections(m,"mandatory",MatchEngine.RULES):(String)p.get("mandatory");
    String priority=text(m,"priority",(String)p.get("priority"),40);
    if(!priority.isEmpty()&&!MatchEngine.RULES.contains(priority))throw err(HttpStatus.BAD_REQUEST,"Invalid priority");
    boolean confirmed=Boolean.TRUE.equals(m.getOrDefault("confirmed",p.get("confirmed")));
    Collections.addAll(values,mandatory,priority,confirmed,uid);
    db.update("UPDATE profiles SET "+String.join(",",updates)+",mandatory=?,priority=?,confirmed=? WHERE id=?",values.toArray());
    var saved=profile(uid);
    for(String key:mandatory.split(","))if(!key.isEmpty()&&
      (MatchEngine.value(saved,key).isEmpty()||(!confirmed&&MatchEngine.KEYS.contains(key))))
      throw err(HttpStatus.BAD_REQUEST,"Confirm a specific answer before requiring "+key);
    if(m.containsKey("intentions")){
      String intentions=selections(m,"intentions",LOOK);
      if(intentions.isEmpty())throw err(HttpStatus.BAD_REQUEST,"Choose at least one intention");
      db.update("UPDATE profiles SET intentions=?,looking=? WHERE id=?",intentions,intentions.split(",")[0],uid);
    }else if(m.containsKey("looking"))db.update("UPDATE profiles SET intentions=looking WHERE id=?",uid);
    db.update("UPDATE accounts SET profile_complete=TRUE,profile_review='NONE' WHERE id=?",uid);
    return profile(uid);
  }

  private boolean visiblePeer(long uid, long target) {
    if (uid == target || !access.activePeer(target)) return false;
    var p = profile(target);
    return Boolean.TRUE.equals(p.get("profileComplete")) && !Boolean.TRUE.equals(p.get("guest"))
        && Boolean.TRUE.equals(profile(uid).get("guest")) == Boolean.TRUE.equals(p.get("sample"));
  }

  private boolean blocked(long a, long b) {
    return db.queryForObject(
            "SELECT COUNT(*) FROM blocks WHERE (user_id=? AND target_id=?) OR (user_id=? AND"
                + " target_id=?)",
            Integer.class,
            a,
            b,
            b,
            a)
        > 0;
  }

  @GetMapping("/matches")
  public List<Map<String,Object>> matches(HttpSession s,@RequestParam(defaultValue="") String q,@RequestParam(defaultValue="") String area,@RequestParam(defaultValue="0") int maxBudget){
    long uid=id(s);var me=profile(uid);boolean demo=Boolean.TRUE.equals(me.get("guest"));
    if(q.length()>100||area.length()>100||maxBudget<0||maxBudget>500000)throw err(HttpStatus.BAD_REQUEST,"Invalid search filters");
    if(!Boolean.TRUE.equals(me.get("profileComplete")))return List.of();
    String query="SELECT p.*,a.sample,(a.profile_review='APPROVED') AS reviewed, CASE WHEN EXISTS(SELECT 1 FROM favorites f WHERE f.user_id=? AND f.target_id=p.id) THEN TRUE ELSE FALSE END AS saved FROM profiles p JOIN accounts a ON p.id=a.id WHERE p.discoverable AND p.id<>? AND a.guest=FALSE AND a.sample=? AND a.role='USER' AND a.state='ACTIVE' AND a.profile_complete=TRUE AND (a.email_verified=TRUE OR ?=FALSE OR a.sample=TRUE) AND NOT EXISTS(SELECT 1 FROM blocks b WHERE (b.user_id=? AND b.target_id=p.id) OR (b.target_id=? AND b.user_id=p.id)) AND (?='' OR LOWER(p.area)=LOWER(?)) AND (?=0 OR p.min_budget<=?) AND (?='' OR LOWER(CONCAT(p.name,' ',p.occupation,' ',p.area,' ',p.city,' ',p.bio)) LIKE ?) ORDER BY CASE WHEN LOWER(p.city)=LOWER(?) THEN 0 ELSE 1 END, CASE WHEN p.min_budget<=? AND p.max_budget>=? THEN 0 ELSE 1 END, p.id DESC FETCH FIRST 500 ROWS ONLY";
    var all=rows(query,uid,uid,demo,config.requireEmail,uid,uid,area,area,maxBudget,maxBudget,q,"%"+q.toLowerCase(Locale.ROOT)+"%",me.get("city"),me.get("maxBudget"),me.get("minBudget"));
    List<Map<String,Object>> result=new ArrayList<>();
    for(var p:all){
      var match=MatchEngine.compare(me,p);
      if(!match.eligible())continue;
      p.put("match",match);
      p.put("matchMethod","weighted");
      p.remove("mandatory");p.remove("priority");
      result.add(p);
    }
    result.sort(Comparator.comparingInt((Map<String,Object> p)->{
      var match=(MatchEngine.Result)p.get("match");
      return match.scorable()?match.score():-1;
    }).reversed());
    return result;
  }

  @PostMapping("/favorites/{target}")
  public Map<String, Object> favorite(@PathVariable long target, HttpServletRequest r) {
    csrf(r);
    long uid = id(r.getSession());
    if (!visiblePeer(uid, target) || blocked(uid, target))
      throw err(HttpStatus.BAD_REQUEST, "Unavailable");
    int n = db.update("DELETE FROM favorites WHERE user_id=? AND target_id=?", uid, target);
    if (n == 0) db.update("INSERT INTO favorites VALUES(?,?)", uid, target);
    return Map.of("saved", n == 0);
  }

  @PostMapping("/connections/{target}")
  @Transactional
  public Map<String, Object> connect(@PathVariable long target, HttpServletRequest r) {
    csrf(r);
    long uid = id(r.getSession());
    ready(uid);
    if (!visiblePeer(uid, target) || blocked(uid, target))
      throw err(HttpStatus.BAD_REQUEST, "Unavailable profile");
    var p=profile(target);
    db.queryForObject("SELECT id FROM accounts WHERE id=? FOR UPDATE",Long.class,Math.min(uid,target));
    var existing =
        rows(
            "SELECT * FROM connections WHERE (sender=? AND receiver=?) OR (sender=? AND"
                + " receiver=?)",
            uid,
            target,
            target,
            uid);
    if (!existing.isEmpty()) {
      var c = existing.getFirst();
      if (((Number) c.get("receiver")).longValue() == uid && "PENDING".equals(c.get("status"))) {
        db.update("UPDATE connections SET status='ACCEPTED' WHERE id=?", c.get("id"));
        c.put("status", "ACCEPTED");
      }
      return c;
    }
    long cid =
        insert(
            "INSERT INTO connections(sender,receiver,status) VALUES(?,?,?)",
            uid,
            target,
            Boolean.TRUE.equals(p.get("sample")) ? "ACCEPTED" : "PENDING");
    org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
      new org.springframework.transaction.support.TransactionSynchronization(){
        public void afterCommit(){inbox.signal(target);}
      });
    return first("SELECT * FROM connections WHERE id=?", cid);
  }

  private Map<String, Object> conversation(long uid, long cid) {
    var c =
        first("SELECT * FROM connections WHERE id=? AND (sender=? OR receiver=?)", cid, uid, uid);
    long other =
        ((Number) c.get("sender")).longValue() == uid
            ? ((Number) c.get("receiver")).longValue()
            : ((Number) c.get("sender")).longValue();
    if (blocked(uid, other)||!access.activePeer(other)) throw err(HttpStatus.FORBIDDEN, "Conversation unavailable");
    return c;
  }

  @GetMapping("/connections/{cid}/fit")
  public MatchEngine.Result fit(@PathVariable long cid,HttpSession session) {
    long uid=id(session);
    var c=conversation(uid,cid);
    if(!Set.of("PENDING","ACCEPTED").contains(c.get("status")))throw err(HttpStatus.FORBIDDEN,"Conversation unavailable");
    long sender=((Number)c.get("sender")).longValue();
    long other=sender==uid?((Number)c.get("receiver")).longValue():sender;
    return MatchEngine.compare(profile(uid),profile(other));
  }

  @GetMapping("/connections")
  public List<Map<String, Object>> connections(HttpSession s) {
    long uid = id(s);
    boolean demo=config.demo;
    var result=rows("""
        SELECT p.id,p.name,p.avatar,p.city,p.area,a.sample,
          (SELECT COUNT(*) FROM messages m WHERE m.connection_id=c.id AND m.sender=a.id AND m.read_at IS NULL) AS unread,
          c.id AS connection_id,c.sender,c.receiver,c.status,c.created_at,
          (SELECT m.body FROM messages m WHERE m.connection_id=c.id ORDER BY m.id DESC LIMIT 1) AS last_message
        FROM connections c JOIN accounts a ON a.id=CASE WHEN c.sender=? THEN c.receiver ELSE c.sender END
        JOIN profiles p ON p.id=a.id
        WHERE (c.sender=? OR c.receiver=?) AND a.state='ACTIVE' AND a.role='USER'
          AND a.sample=? AND NOT a.guest AND (a.email_verified OR NOT ?)
          AND NOT EXISTS(SELECT 1 FROM blocks b WHERE (b.user_id=? AND b.target_id=a.id)
            OR (b.target_id=? AND b.user_id=a.id))
        ORDER BY c.id DESC
        """,uid,uid,uid,demo,config.requireEmail,uid,uid);
    for(var entry:result){
      var person=new LinkedHashMap<>(entry);
      entry.clear();
      for(String key:List.of("sender","receiver","status","createdAt","lastMessage","unread"))
        entry.put(key,person.remove(key));
      entry.put("id",person.remove("connectionId"));
      entry.putIfAbsent("lastMessage","Start with a friendly hello");
      entry.put("person",person);
    }
    return result;
  }

  @PostMapping("/connections/{cid}/respond")
  public Map<String, Object> respond(
      @PathVariable long cid, @RequestBody Map<String, Object> m, HttpServletRequest r) {
    csrf(r);
    long uid = id(r.getSession());
    var c = conversation(uid, cid);
    if (((Number) c.get("receiver")).longValue() != uid || !"PENDING".equals(c.get("status")))
      throw err(HttpStatus.FORBIDDEN, "Cannot respond");
    String status = Boolean.TRUE.equals(m.get("accept")) ? "ACCEPTED" : "DECLINED";
    if(db.update("UPDATE connections SET status=? WHERE id=? AND status='PENDING'",status,cid)!=1)
      throw err(HttpStatus.CONFLICT,"Request already answered");
    inbox.signal(((Number)c.get("sender")).longValue());
    return Map.of("status", status);
  }

  @GetMapping("/messages/{cid}")
  public List<Map<String, Object>> messages(@PathVariable long cid, HttpSession s,
      @RequestParam(defaultValue="50") int limit, @RequestParam(required=false) Long before) {
    var c = conversation(id(s), cid);
    if (!"ACCEPTED".equals(c.get("status"))) return List.of();
    if(limit<1 || limit>100 || (before!=null && before<=0)) throw err(HttpStatus.BAD_REQUEST,"Invalid message page");
    return rows("SELECT id,connection_id,sender,body,sent_at,read_at FROM messages WHERE connection_id=? AND id<? ORDER BY id DESC LIMIT ?",
        cid,before==null?Long.MAX_VALUE:before,limit).reversed();
  }

  @PostMapping("/messages/{cid}/read/{through}")
  public void read(@PathVariable long cid,@PathVariable long through,HttpServletRequest request){
    csrf(request);
    long uid=id(request.getSession());
    var c=conversation(uid,cid);
    if(!"ACCEPTED".equals(c.get("status")))throw err(HttpStatus.FORBIDDEN,"Not connected");
    int changed=db.update("UPDATE messages SET read_at=CURRENT_TIMESTAMP WHERE connection_id=? AND sender<>? AND id<=? AND read_at IS NULL",cid,uid,through);
    if(changed>0)signalOther(uid,c);
  }

  private void signalOther(long uid,Map<String,Object> connection){
    long sender=(long)connection.get("sender");
    inbox.signal(uid==sender?(long)connection.get("receiver"):sender);
  }

  @PostMapping("/messages/{cid}")
  public Map<String, Object> send(
      @PathVariable long cid, @RequestBody Map<String, Object> m, HttpServletRequest r) {
    csrf(r);
    long uid = id(r.getSession());
    ready(uid);
    var c = conversation(uid, cid);
    if (!"ACCEPTED".equals(c.get("status")))
      throw err(HttpStatus.FORBIDDEN, "Both people must accept first");
    long mid =
        insert(
            "INSERT INTO messages(connection_id,sender,body) VALUES(?,?,?)",
            cid,
            uid,
            required(m, "body", 2000));
    signalOther(uid,c);
    return first("SELECT * FROM messages WHERE id=?", mid);
  }

  @PostMapping("/profile/review")
  public void submitReview(HttpServletRequest req){
    csrf(req);
    long uid=id(req.getSession());
    if(db.update("UPDATE accounts SET profile_review='PENDING' WHERE id=? AND role='USER' AND profile_complete AND NOT guest AND profile_review IN ('NONE','REJECTED')",uid)!=1)
      throw err(HttpStatus.CONFLICT,"Complete your profile or check review status");
  }

  @PostMapping("/rooms/{rid}/open")
  public void countOpen(@PathVariable long rid,HttpServletRequest req){
    csrf(req);
    long uid=id(req.getSession());
    if(db.update("""
      UPDATE rooms SET detail_opens=detail_opens+1
      WHERE id=? AND owner_id<>? AND active AND review_state='APPROVED'
        AND owner_id IN (SELECT id FROM accounts WHERE state='ACTIVE' AND role='USER' AND profile_complete
          AND sample=? AND NOT guest AND (email_verified OR NOT ?))
        AND NOT EXISTS(SELECT 1 FROM blocks WHERE (user_id=? AND target_id=rooms.owner_id)
          OR (user_id=rooms.owner_id AND target_id=?))
      """,rid,uid,config.demo,config.requireEmail,uid,uid)!=1)throw err(HttpStatus.NOT_FOUND,"Room unavailable");
  }

  private boolean postgis;
  @PostConstruct void spatial(){
    if(config.jdbc.startsWith("jdbc:postgresql:"))
      postgis=Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM pg_extension WHERE extname='postgis')",Boolean.class));
  }

  @GetMapping("/rooms")
  public List<Map<String,Object>> rooms(HttpSession s,@RequestParam(defaultValue="") String q,
      @RequestParam(defaultValue="") String area,@RequestParam(defaultValue="") String facility,@RequestParam(defaultValue="") String listedBy,
      @RequestParam(defaultValue="0") int maxRent,@RequestParam(defaultValue="0") int offset,
      @RequestParam(defaultValue="false") boolean mine,
      @RequestHeader(value="X-Search-Lat",required=false) Double lat,
      @RequestHeader(value="X-Search-Lng",required=false) Double lng,
      @RequestParam(defaultValue="0") int radius){
    long uid=id(s);var viewer=profile(uid);boolean demo=config.demo;
    if(area.length()>100 || q.length()>100 || offset<0 || maxRent<0 || (!facility.isEmpty()&&!FACILITIES.contains(facility))
        || !Set.of("","TENANT","OWNER").contains(listedBy))throw err(HttpStatus.BAD_REQUEST,"Invalid filters");
    var args=new ArrayList<Object>(List.of(uid,uid,config.billingReady()?billing.provider():"disabled",
        uid,demo,config.requireEmail,uid,uid,mine,uid,area,area,q,"%"+q.toLowerCase(Locale.ROOT)+"%",
        listedBy,listedBy,maxRent,maxRent,facility,"%,"+facility+",%"));
    String near="";
    if(radius!=0){
      if(!Set.of(1,5,10).contains(radius))throw err(HttpStatus.BAD_REQUEST,"Unsupported radius");
      Geo.coordinate(lat,90);Geo.coordinate(lng,180);
      near=Geo.within(postgis);
      args.add(lng);args.add(lat);
      if(!postgis)args.add(lat);
      args.add(radius*1000.0);
    }
    args.add(offset);
    var list=rows("""
      SELECT r.id,r.map_lat,r.map_lng,r.owner_id,r.title,r.area,r.city,r.rent,r.deposit,r.available,r.type,
             r.description,r.image,r.verified,r.active,r.review_state,
             r.listed_by,r.vacancy_state,r.maintenance,r.furnishing,r.occupants,r.vacancies,
             r.house_rules,r.facilities,r.paid_facilities,r.sleep,r.clean,r.smoke,r.pet,
             (SELECT COUNT(*) FROM room_photos img WHERE img.room_id=r.id) AS photo_count,
             CASE WHEN r.owner_id=? THEN r.detail_opens END AS detail_opens,
             CASE WHEN r.owner_id=? THEN r.review_note END AS review_note,
             p.name AS owner_name,a.sample,
             EXISTS(SELECT 1 FROM subscriptions sub WHERE sub.user_id=a.id AND sub.plan_code='PRO'
               AND sub.provider=CASE WHEN a.guest THEN 'demo' ELSE ? END
               AND sub.status IN ('ACTIVE','CANCEL_AT_END') AND sub.period_end>CURRENT_TIMESTAMP) AS featured
      FROM rooms r JOIN profiles p ON p.id=r.owner_id JOIN accounts a ON a.id=p.id
      WHERE (r.owner_id=? OR (r.active AND r.review_state='APPROVED' AND a.state='ACTIVE'
        AND a.profile_complete AND a.sample=? AND NOT a.guest AND a.role='USER'
        AND (a.email_verified OR NOT ?)))
      AND NOT EXISTS(SELECT 1 FROM blocks b WHERE (b.user_id=? AND b.target_id=a.id)
        OR (b.target_id=? AND b.user_id=a.id))
      AND r.vacancy_state<>'DELETED' AND (NOT ? OR r.owner_id=?) AND (?='' OR r.area=?)
      AND (?='' OR LOWER(CONCAT(r.title,' ',r.area,' ',r.city)) LIKE ?)
      AND (?='' OR r.listed_by=?) AND (?=0 OR r.rent<=?)
      AND (?='' OR CONCAT(',',r.facilities,',',r.paid_facilities,',') LIKE ?)
      """+near+" ORDER BY featured DESC,r.id DESC LIMIT 250 OFFSET ?",args.toArray());
    for(var room:list){
      if(radius!=0)room.put("distanceM",Math.round(Geo.distance(lat,lng,(double)room.get("mapLat"),(double)room.get("mapLng"))));
      if(room.get("reviewNote")==null)room.remove("reviewNote");
      if(Boolean.TRUE.equals(viewer.get("profileComplete")) && ((Number)room.get("ownerId")).longValue()!=uid){
        List<String> matches=new ArrayList<>(),differences=new ArrayList<>();
        for(String key:List.of("sleep","clean","pet","smoke")){
          String expected=room.get(key).toString(),actual=viewer.get(key).toString();
          if(expected.isBlank()||actual.isBlank()||expected.equals("Flexible")||actual.equals("Flexible"))continue;
          (expected.equals(actual)?matches:differences).add(expected);
        }
        room.put("compatibility",Map.of("matches",matches,"discuss",differences,
          "withinBudget",((Number)room.get("rent")).intValue()+((Number)room.get("maintenance")).intValue()
            <=((Number)viewer.get("maxBudget")).intValue()));
      }
    }
    return list;
  }

  private static final Set<String> FACILITIES=Set.of("Washing machine","Water purifier","Refrigerator",
      "Furniture","Wi-Fi","Geyser","Parking","Kitchen appliances","Bed","Wardrobe","Air conditioning",
      "Balcony","Lift","Power backup","Security","Study table","Housekeeping");
  private String selections(Map<String,Object> data,String key,Set<String> allowed){
    Object value=data.getOrDefault(key,List.of());
    if(!(value instanceof List<?> list) || list.size()>allowed.size())
      throw err(HttpStatus.BAD_REQUEST,"Invalid "+key);
    Set<String> names=new LinkedHashSet<>();
    for(Object item:list){
      if(!(item instanceof String name)||!allowed.contains(name)||!names.add(name))
        throw err(HttpStatus.BAD_REQUEST,"Invalid "+key);
    }
    return String.join(",",names);
  }

  private void quota(long uid,long exclude){
    db.queryForObject("SELECT id FROM accounts WHERE id=? FOR UPDATE",Long.class,uid);
    int limit=billing.roomLimit(uid);
    if(db.queryForObject("SELECT COUNT(*) FROM rooms WHERE owner_id=? AND active AND id<>?",Integer.class,uid,exclude)>=limit)
      throw err(HttpStatus.CONFLICT,"Your plan allows "+limit+" active listing(s). Pause another listing first.");
  }

  @PostMapping("/rooms") @Transactional
  public Map<String,Object> room(@RequestBody Map<String,Object> m,HttpServletRequest r){
    return saveRoom(null,m,r);
  }

  @PutMapping("/rooms/{rid}") @Transactional
  public Map<String,Object> editRoom(@PathVariable long rid,@RequestBody Map<String,Object> m,HttpServletRequest r){
    return saveRoom(rid,m,r);
  }

  private Map<String,Object> saveRoom(Long rid,Map<String,Object> m,HttpServletRequest r){
    csrf(r);
    long uid=id(r.getSession());
    ready(uid);
    if(!"USER".equals(profile(uid).get("role")))throw err(HttpStatus.FORBIDDEN,"Use a member account");
    String included=selections(m,"facilities",FACILITIES),paid=selections(m,"paidFacilities",FACILITIES);
    if(!included.isEmpty()&&!paid.isEmpty()&&!Collections.disjoint(Arrays.asList(included.split(",")),Arrays.asList(paid.split(","))))
      throw err(HttpStatus.BAD_REQUEST,"Choose one price per facility");
    String title=required(m,"title",140),area=required(m,"area",100),city=required(m,"city",80),
      type=choice(m,"type","Private room",Set.of("Private room","Shared room","Entire flat")),
      available=date(m,"available",LocalDate.now().toString()),description=required(m,"description",1000);
    int rent=num(m,"rent",15000,1000,500000),deposit=num(m,"deposit",0,0,2000000);
    String review=config.demo?"APPROVED":"PENDING";
    if(rid==null){
      quota(uid,0);
      rid=insert("INSERT INTO rooms(owner_id,title,area,city,rent,deposit,available,type,description,image,verified,review_state) VALUES(?,?,?,?,?,?,?,?,?,?,FALSE,?)",
         uid,title,area,city,rent,deposit,available,type,description,"/images/room3.jpg",review);
    }
    if(db.update("""
      UPDATE rooms SET title=?,area=?,city=?,rent=?,deposit=?,available=?,type=?,description=?,
        listed_by=?,maintenance=?,furnishing=?,occupants=?,vacancies=?,house_rules=?,facilities=?,paid_facilities=?,
        sleep=?,clean=?,smoke=?,pet=?,review_state=?,review_note='',verified=FALSE
      WHERE id=? AND owner_id=? AND vacancy_state<>'DELETED'
      """,title,area,city,rent,deposit,available,type,description,
      choice(m,"listedBy","TENANT",Set.of("TENANT","OWNER")),num(m,"maintenance",0,0,500000),
      choice(m,"furnishing","Unspecified",Set.of("Unspecified","Fully furnished","Semi-furnished","Unfurnished")),
      num(m,"occupants",1,0,100),num(m,"vacancies",1,1,100),text(m,"houseRules","",1000),included,paid,
      preference(m,"sleep",SLEEP),preference(m,"clean",CLEAN),preference(m,"smoke",SMOKE),preference(m,"pet",PET),
      review,rid,uid)!=1)throw err(HttpStatus.NOT_FOUND,"Listing unavailable");
    db.update("UPDATE visits SET address=NULL,revision=revision+1 WHERE room_id=? AND address IS NOT NULL",rid);
    if(m.containsKey("mapLat")||m.containsKey("mapLng")){
      boolean clear=m.get("mapLat")==null&&m.get("mapLng")==null;
      db.update("UPDATE rooms SET map_lat=?,map_lng=? WHERE id=?",clear?null:Geo.approximate(m.get("mapLat"),90),
          clear?null:Geo.approximate(m.get("mapLng"),180),rid);
    }
    return first("SELECT * FROM rooms WHERE id=?",rid);
  }

  private String preference(Map<String,Object> data,String key,Set<String> choices){
    return text(data,key,"",40).isBlank()?"":choice(data,key,"",choices);
  }

  @PutMapping("/rooms/{rid}/state") @Transactional
  public Map<String,Object> state(@PathVariable long rid,@RequestBody Map<String,Object> m,HttpServletRequest r){
    csrf(r);
    long uid=id(r.getSession());
    String state=choice(m,"state","",Set.of("OPEN","PAUSED","FILLED"));
    if(state.equals("OPEN")){ready(uid);quota(uid,rid);}
    if(db.update("UPDATE rooms SET active=?,vacancy_state=? WHERE id=? AND owner_id=? AND vacancy_state<>'DELETED'",
        state.equals("OPEN"),state,rid,uid)!=1)throw err(HttpStatus.NOT_FOUND,"Listing unavailable");
    db.update("UPDATE visits SET address=NULL,revision=revision+1 WHERE room_id=? AND address IS NOT NULL",rid);
    return Map.of("state",state);
  }

  @DeleteMapping("/rooms/{rid}") @Transactional
  public Map<String,Object> unlist(@PathVariable long rid,HttpServletRequest r){
    csrf(r);
    if(db.update("UPDATE rooms SET active=FALSE,vacancy_state='DELETED' WHERE id=? AND owner_id=? AND vacancy_state<>'DELETED'",
         rid,id(r.getSession()))!=1)throw err(HttpStatus.NOT_FOUND,"Listing unavailable");
    db.update("UPDATE visits SET address=NULL,revision=revision+1 WHERE room_id=? AND address IS NOT NULL",rid);
    return Map.of("ok",true);
  }

  @GetMapping("/agreements")
  public List<Map<String, Object>> agreements(HttpSession s) {
    return rows("SELECT * FROM agreements WHERE owner_id=? ORDER BY updated_at DESC", id(s));
  }

  @PostMapping("/agreements")
  public Map<String, Object> agreement(@RequestBody Map<String, Object> m, HttpServletRequest r) {
    csrf(r);
    long uid = id(r.getSession());
    String title = required(m, "title", 150), rules = required(m, "rules", 10000);
    long aid =
        insert("INSERT INTO agreements(owner_id,title,rules) VALUES(?,?,?)", uid, title, rules);
    return first("SELECT * FROM agreements WHERE id=?", aid);
  }

  @PutMapping("/agreements/{aid}")
  public Map<String, Object> editAgreement(
      @PathVariable long aid, @RequestBody Map<String, Object> m, HttpServletRequest r) {
    csrf(r);
    if (db.update(
            "UPDATE agreements SET title=?,rules=?,updated_at=CURRENT_TIMESTAMP WHERE id=? AND"
                + " owner_id=?",
            required(m, "title", 150),
            required(m, "rules", 10000),
            aid,
            id(r.getSession()))
        != 1) throw err(HttpStatus.NOT_FOUND, "Agreement not found");
    return first("SELECT * FROM agreements WHERE id=?", aid);
  }

  @DeleteMapping("/agreements/{aid}")
  public Map<String, Object> deleteAgreement(@PathVariable long aid, HttpServletRequest r) {
    csrf(r);
    if (db.update("DELETE FROM agreements WHERE id=? AND owner_id=?", aid, id(r.getSession())) != 1)
      throw err(HttpStatus.NOT_FOUND, "Agreement not found");
    return Map.of("ok", true);
  }

  @PostMapping("/block/{target}")
  public Map<String, Object> block(@PathVariable long target, HttpServletRequest r) {
    csrf(r);
    long uid = id(r.getSession());
    if (!visiblePeer(uid, target)) throw err(HttpStatus.BAD_REQUEST, "Unavailable profile");
    try{db.update("INSERT INTO blocks(user_id,target_id) VALUES(?,?)",uid,target);}catch(DuplicateKeyException ignored){}
    db.update("UPDATE visits SET address=NULL,revision=revision+1 WHERE address IS NOT NULL AND connection_id IN (SELECT id FROM connections WHERE (sender=? AND receiver=?) OR (sender=? AND receiver=?))",uid,target,target,uid);
    return Map.of("ok", true);
  }

  @PostMapping("/report/{target}")
  public Map<String, Object> report(
      @PathVariable long target, @RequestBody Map<String, Object> m, HttpServletRequest r) {
    csrf(r);
    long uid = id(r.getSession());
    if (!visiblePeer(uid, target)) throw err(HttpStatus.BAD_REQUEST, "Unavailable profile");
    db.update(
        "INSERT INTO reports(reporter,target_id,reason) VALUES(?,?,?)",
        uid,
        target,
        required(m, "reason", 500));
    return Map.of("ok", true);
  }
}
