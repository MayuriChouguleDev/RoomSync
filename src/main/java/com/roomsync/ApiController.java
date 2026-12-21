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
  private final MlClient ml;
  private final EmailService emailService;
  private final BillingService billing;
  private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);

  public ApiController(JdbcTemplate db, CloudSettings config, DbAccess access, MlClient ml, EmailService emailService, BillingService billing) {
    this.db=db; this.config=config;this.access=access;this.ml=ml;this.emailService=emailService;this.billing=billing;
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
  private void ready(long uid){access.verified(uid);if(!Boolean.TRUE.equals(profile(uid).get("profileComplete")))throw err(HttpStatus.FORBIDDEN,"Complete your profile before connecting or listing a room.");}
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
        "SELECT p.*,a.sample,a.guest,a.role,a.state,a.email_verified,a.profile_complete FROM profiles p JOIN accounts a ON p.id=a.id WHERE p.id=?",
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
        "INSERT INTO profiles VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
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
    HttpSession ss = req.getSession();
    req.changeSessionId();
    ss.setAttribute("uid", uid);
    ss.setAttribute("epoch",first("SELECT session_epoch FROM accounts WHERE id=?",uid).get("sessionEpoch"));
    ss.setAttribute("csrf", UUID.randomUUID().toString());
    return Map.of("profile", profile(uid), "csrf", ss.getAttribute("csrf"));
  }

  @GetMapping("/me")
  public Map<String, Object> me(HttpSession s) {
    return Map.of("profile", profile(id(s)), "csrf", s.getAttribute("csrf"));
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
                        "SELECT id FROM profiles WHERE name='Isha Mehta' ORDER BY id FETCH FIRST 1"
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

  @PostMapping("/auth/login")
  public Map<String, Object> login(@RequestBody Map<String, Object> m, HttpServletRequest r) {
    String email = required(m, "email", 180).toLowerCase(Locale.ROOT),
        pass = DbAccess.password(m);
    var a =
        rows(
            "SELECT id,password_hash FROM accounts WHERE email=? AND sample=FALSE AND guest=FALSE AND state='ACTIVE'",
            email);
    if (a.isEmpty() || !encoder.matches(pass, (String) a.getFirst().get("passwordHash")))
      throw err(HttpStatus.UNAUTHORIZED, "Incorrect email or password");
    return signedIn(r, ((Number) a.getFirst().get("id")).longValue());
  }

  @PostMapping("/auth/logout")
  public Map<String, Object> logout(HttpServletRequest r) {
    csrf(r);
    r.getSession().invalidate();
    return Map.of("ok", true);
  }

  @PutMapping("/profile")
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
    db.update("UPDATE accounts SET profile_complete=TRUE WHERE id=?",uid);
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
    String query="SELECT p.*,a.sample, CASE WHEN EXISTS(SELECT 1 FROM favorites f WHERE f.user_id=? AND f.target_id=p.id) THEN TRUE ELSE FALSE END AS saved FROM profiles p JOIN accounts a ON p.id=a.id WHERE p.id<>? AND a.guest=FALSE AND a.sample=? AND a.role='USER' AND a.state='ACTIVE' AND a.profile_complete=TRUE AND (a.email_verified=TRUE OR ?=FALSE OR a.sample=TRUE) AND NOT EXISTS(SELECT 1 FROM blocks b WHERE (b.user_id=? AND b.target_id=p.id) OR (b.target_id=? AND b.user_id=p.id)) AND (?='' OR LOWER(p.area)=LOWER(?)) AND (?=0 OR p.min_budget<=?) AND (?='' OR LOWER(CONCAT(p.name,' ',p.occupation,' ',p.area,' ',p.city,' ',p.bio)) LIKE ?) ORDER BY CASE WHEN LOWER(p.city)=LOWER(?) THEN 0 ELSE 1 END, CASE WHEN p.min_budget<=? AND p.max_budget>=? THEN 0 ELSE 1 END, p.id DESC FETCH FIRST 500 ROWS ONLY";
    var all=rows(query,uid,uid,demo,config.requireEmail,uid,uid,area,area,maxBudget,maxBudget,q,"%"+q.toLowerCase(Locale.ROOT)+"%",me.get("city"),me.get("maxBudget"),me.get("minBudget"));
    List<Map<String,Object>> result=new ArrayList<>();
    for(var p:all){p.put("match",MatchEngine.compare(me,p));p.put("matchMethod","rule-based");result.add(p);}
    Map<Long,Integer> scores=ml.rank(result);
    for(var p:result){long target=((Number)p.get("id")).longValue();var m=(MatchEngine.Result)p.get("match");if(m.eligible()&&scores.containsKey(target)){p.put("match",new MatchEngine.Result(scores.get(target),true,m.factors(),m.conflicts()));p.put("matchMethod","python-content-knn");}}
    result.sort(Comparator.comparing((Map<String,Object> p)->((MatchEngine.Result)p.get("match")).eligible()).reversed().thenComparing(p->((MatchEngine.Result)p.get("match")).score(),Comparator.reverseOrder()));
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
    var p = profile(target);
    if (!visiblePeer(uid, target) || blocked(uid, target))
      throw err(HttpStatus.BAD_REQUEST, "Unavailable profile");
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

  @GetMapping("/connections")
  public List<Map<String, Object>> connections(HttpSession s) {
    long uid = id(s);
    List<Map<String, Object>> result = new ArrayList<>();
    for (var c :
        rows("SELECT * FROM connections WHERE sender=? OR receiver=? ORDER BY id DESC", uid, uid)) {
      long other =
          ((Number) c.get("sender")).longValue() == uid
              ? ((Number) c.get("receiver")).longValue()
              : ((Number) c.get("sender")).longValue();
      if (blocked(uid, other)||!access.activePeer(other)) continue;
      c.put("person", profile(other));
      var last =
          rows(
              "SELECT body,sent_at FROM messages WHERE connection_id=? ORDER BY id DESC FETCH FIRST"
                  + " 1 ROW ONLY",
              c.get("id"));
      c.put(
          "lastMessage",
          last.isEmpty() ? "Start with a friendly hello" : last.getFirst().get("body"));
      result.add(c);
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
    db.update("UPDATE connections SET status=? WHERE id=?", status, cid);
    return Map.of("status", status);
  }

  @GetMapping("/messages/{cid}")
  public List<Map<String, Object>> messages(@PathVariable long cid, HttpSession s) {
    var c = conversation(id(s), cid);
    if (!"ACCEPTED".equals(c.get("status"))) return List.of();
    return rows("SELECT * FROM messages WHERE connection_id=? ORDER BY id", cid);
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
    return first("SELECT * FROM messages WHERE id=?", mid);
  }

  @GetMapping("/rooms")
  public List<Map<String,Object>> rooms(HttpSession s){
    long uid=id(s);boolean demo=Boolean.TRUE.equals(profile(uid).get("guest"));
    var list=rows("SELECT r.*,p.name AS owner_name,a.sample FROM rooms r JOIN profiles p ON r.owner_id=p.id JOIN accounts a ON a.id=p.id WHERE ((r.active=TRUE AND r.review_state='APPROVED' AND a.state='ACTIVE' AND a.profile_complete=TRUE) OR r.owner_id=?) AND (a.sample=? OR r.owner_id=?) AND (a.guest=FALSE OR r.owner_id=?) ORDER BY r.id DESC FETCH FIRST 250 ROWS ONLY",uid,demo,uid,uid);
    List<Map<String,Object>> filtered=new ArrayList<>();
    for(var x:list){long owner=((Number)x.get("ownerId")).longValue();if(blocked(uid,owner))continue; if(owner!=uid)x.remove("reviewNote");x.put("featured",billing.activePlan(owner).equals("PRO"));filtered.add(x);}
    filtered.sort(Comparator.comparing((Map<String,Object> r)->Boolean.TRUE.equals(r.get("featured"))).reversed());return filtered;
  }

  @PostMapping("/rooms")
  @Transactional
  public Map<String,Object> room(@RequestBody Map<String,Object> m,HttpServletRequest r){
    csrf(r);long uid=id(r.getSession());ready(uid);
    // Lock the owner row to prevent simultaneous requests exceeding the plan quota.
    db.queryForObject("SELECT id FROM accounts WHERE id=? FOR UPDATE",Long.class,uid);
    int limit=billing.roomLimit(uid);
    if(db.queryForObject("SELECT COUNT(*) FROM rooms WHERE owner_id=? AND active=TRUE AND review_state<>'REJECTED'",Integer.class,uid)>=limit)
      throw err(HttpStatus.CONFLICT,"Your plan allows "+limit+" active room listing(s). Unlist a room or upgrade.");
    String review=Boolean.TRUE.equals(profile(uid).get("guest"))?"APPROVED":"PENDING";
    long rid=insert("INSERT INTO rooms(owner_id,title,area,city,rent,deposit,available,type,description,image,verified,review_state) VALUES(?,?,?,?,?,?,?,?,?,?,FALSE,?)",
       uid,required(m,"title",140),required(m,"area",100),required(m,"city",80),num(m,"rent",15000,1000,500000),num(m,"deposit",0,0,2000000),date(m,"available",LocalDate.now().toString()),choice(m,"type","Private room",Set.of("Private room","Shared room","Entire flat")),required(m,"description",1000),"/images/room3.jpg",review);
    return first("SELECT * FROM rooms WHERE id=?",rid);
  }

  @DeleteMapping("/rooms/{rid}")
  public Map<String, Object> unlist(@PathVariable long rid, HttpServletRequest r) {
    csrf(r);
    if (db.update(
            "UPDATE rooms SET active=FALSE WHERE id=? AND owner_id=?", rid, id(r.getSession()))
        != 1) throw err(HttpStatus.NOT_FOUND, "Room not found");
    return Map.of("ok", true);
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
