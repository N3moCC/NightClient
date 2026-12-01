package dev.nightclient.cosmetics;

import dev.nightclient.i18n.I18n;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class HwSpheres {
  public static final String DEFAULT_SELECTED = "cerber";

  public static final class Sphere {
    public final String id;
    public final String rank;
    public final String nameKey;
    public final String subtitleKey;
    public final String primaryHex;
    public final String secondaryHex;
    public final int accentColor;
    public final String textureHash;

    Sphere(
        String id,
        String rank,
        String primaryHex,
        String secondaryHex,
        int accentColor,
        String textureHash) {
      this.id = id;
      this.rank = rank;
      this.nameKey = "cosmetics.spheres." + id + ".name";
      this.subtitleKey = "cosmetics.spheres." + id + ".subtitle";
      this.primaryHex = primaryHex;
      this.secondaryHex = secondaryHex;
      this.accentColor = accentColor;
      this.textureHash = textureHash;
    }

    public String name(String language) {
      return I18n.text(language, nameKey);
    }

    public String subtitle(String language) {
      return I18n.text(language, subtitleKey);
    }
  }

  private static final List<Sphere> ALL;
  private static final Map<String, Sphere> BY_ID;
  private static final Map<String, Sphere> BY_RANK;
  private static final Map<String, Sphere> BY_TEXTURE_HASH;

  static {
    List<Sphere> list = new ArrayList<Sphere>(10);
    list.add(new Sphere(
        "normal", "NORMAL", "#F699FD", "#888D99", 0xfff699fd,
        "9e95293acbcd4f55faf5947bfc5135038b275a7ab81087341b9ec6e453e839"));
    list.add(new Sphere(
        "epic", "EPIC", "#EA00FD", "#B800D6", 0xffea00fd,
        "163bcaf6d2679d8d7d9bf6a474a48a77a8e91747a1084c09256ebc86cb74811"));
    list.add(new Sphere(
        "legendary", "LEGENDARY", "#0082FD", "#52C0FF", 0xff0082fd,
        "dc9365642c6eddcfedf5b5e14e2bc71257d9e4a3363d123c6f33c55cafbf6d"));
    list.add(new Sphere(
        "mythical", "MYTHICAL", "#FF2020", "#E5AD42", 0xffff2020,
        "faff2eb498e5c6a04484f0c9f785b448479ab213df95ec91176a308a12add70"));
    list.add(new Sphere(
        "cerber", "CERBER", "#D61824", "#A892B8", 0xffd61824,
        "b095a7fd90daa1bbe7069089740e05d0bfc66296ee3c40ee71a4e0a6616b2bbc"));
    list.add(new Sphere(
        "flash", "FLASH", "#6EE4FF", "#1E78E8", 0xff6ee4ff,
        "77400ea19dbd84f75c39ad6823ac4ef786f39f48fc6f84602366ac29b837422"));
    list.add(new Sphere(
        "immortality", "IMMORTAL", "#EF00A4", "#5658FF", 0xffef00a4,
        "83ed4ce23933e66e04df16070644f7599eeb55307f7eafe8d92f40fb3520863c"));
    list.add(new Sphere(
        "armortality", "ARMORTALITY", "#B8F0FF", "#36496E", 0xffb8f0ff,
        "ea62b9de6a26b86869ca22ea40f1bde80a0430a54547becce8fda8707777258f"));
    list.add(new Sphere(
        "eternity", "ETERNITY", "#EF008C", "#E0B65C", 0xffef008c,
        ""));
    list.add(new Sphere(
        "stinger", "STINGER", "#FF2800", "#FF8229", 0xffff2800,
        ""));

    ALL = Collections.unmodifiableList(list);

    Map<String, Sphere> idMap = new LinkedHashMap<String, Sphere>();
    Map<String, Sphere> rankMap = new LinkedHashMap<String, Sphere>();
    Map<String, Sphere> texMap = new LinkedHashMap<String, Sphere>();
    for (Sphere s : list) {
      idMap.put(s.id, s);
      rankMap.put(s.rank, s);
      if (s.textureHash != null && !s.textureHash.isEmpty()) {
        texMap.put(s.textureHash, s);
      }
    }
    BY_ID = Collections.unmodifiableMap(idMap);
    BY_RANK = Collections.unmodifiableMap(rankMap);
    BY_TEXTURE_HASH = Collections.unmodifiableMap(texMap);
  }

  private HwSpheres() {}

  public static List<Sphere> all() {
    return ALL;
  }

  public static Sphere byId(String id) {
    if (id == null) return null;
    return BY_ID.get(id.trim().toLowerCase(Locale.ROOT));
  }

  public static Sphere resolveSelected(String id) {
    Sphere found = byId(id);
    return found != null ? found : BY_ID.get(DEFAULT_SELECTED);
  }

  public static Sphere classify(
      String itemPath,
      boolean isMascot,
      String sphereRank,
      String itemServiceId,
      String displayName,
      String textureUrlOrHash) {
    if (isMascot) return null;
    if (itemPath == null) return null;
    String p = itemPath.toLowerCase(Locale.ROOT);
    int colon = p.indexOf(':');
    if (colon >= 0) p = p.substring(colon + 1);
    if (!"player_head".equals(p) && !"skull".equals(p)) return null;

    if (sphereRank != null && !sphereRank.trim().isEmpty()) {
      String r = sphereRank.trim().toUpperCase(Locale.ROOT);
      Sphere byRank = BY_RANK.get(r);
      if (byRank != null) return byRank;
      if ("IMMORTALITY".equals(r)) return BY_ID.get("immortality");
      if ("AMORTALITY".equals(r)) return BY_ID.get("armortality");
      if ("CERBERUS".equals(r)) return BY_ID.get("cerber");
    }

    if (itemServiceId != null && !itemServiceId.trim().isEmpty()) {
      String svc = itemServiceId.trim().toLowerCase(Locale.ROOT);
      if (svc.contains("талисман") || svc.contains("mascot") || svc.contains("talisman")) {
        return null;
      }
      if (svc.contains("цербер") || svc.contains("cerber")) return BY_ID.get("cerber");
      if (svc.contains("флеш") || svc.contains("flash")) return BY_ID.get("flash");
      if (svc.contains("иммортал") || svc.contains("immortal")) return BY_ID.get("immortality");
      if (svc.contains("армортал") || svc.contains("амортал")
          || svc.contains("armortal") || svc.contains("amortal")) {
        return BY_ID.get("armortality");
      }
      if (svc.contains("eternity") || svc.contains("етернити")) return BY_ID.get("eternity");
      if (svc.contains("stinger") || svc.contains("стингер")) return BY_ID.get("stinger");
      if (svc.contains("мифическ") || svc.contains("mythic")) return BY_ID.get("mythical");
      if (svc.contains("легендарн") || svc.contains("legend")) return BY_ID.get("legendary");
      if (svc.contains("эпическ") || svc.contains("epic")) return BY_ID.get("epic");
      if (svc.contains("обычная_сфера") || svc.contains("normal_sphere")) return BY_ID.get("normal");
    }

    if (displayName != null && !displayName.trim().isEmpty()) {
      String norm = normalizeName(displayName);
      if (norm.contains("талисман") || norm.contains("осколок") || norm.contains("руна")) {
        return null;
      }
      if (norm.contains("сфера") || norm.contains("sphere")) {
        if (norm.contains("цербер") || norm.contains("cerber")) return BY_ID.get("cerber");
        if (norm.contains("флеш") || norm.contains("flash")) return BY_ID.get("flash");
        if (norm.contains("armortality") || norm.contains("amortality")
            || norm.contains("армортал") || norm.contains("амортал")) {
          return BY_ID.get("armortality");
        }
        if (norm.contains("immortality") || norm.contains("иммортал")) {
          return BY_ID.get("immortality");
        }
        if (norm.contains("eternity") || norm.contains("этернити")) return BY_ID.get("eternity");
        if (norm.contains("stinger") || norm.contains("стингер")) return BY_ID.get("stinger");
        if (norm.contains("мифическ") || norm.contains("mythic")) return BY_ID.get("mythical");
        if (norm.contains("легендарн") || norm.contains("legend")) return BY_ID.get("legendary");
        if (norm.contains("эпическ") || norm.contains("epic")) return BY_ID.get("epic");
        if (norm.contains("обычн") || norm.contains("normal") || norm.contains("common")) {
          return BY_ID.get("normal");
        }
      }
    }

    if (textureUrlOrHash != null && !textureUrlOrHash.trim().isEmpty()) {
      String h = extractTextureHash(textureUrlOrHash);
      Sphere byTex = BY_TEXTURE_HASH.get(h);
      if (byTex != null) return byTex;
    }

    return null;
  }

  public static String extractTextureHash(String urlOrHash) {
    if (urlOrHash == null) return "";
    String s = urlOrHash.trim().toLowerCase(Locale.ROOT);
    int texIdx = s.indexOf("/texture/");
    if (texIdx >= 0) {
      s = s.substring(texIdx + "/texture/".length());
    } else {
      int slash = s.lastIndexOf('/');
      if (slash >= 0 && slash + 1 < s.length()) {
        s = s.substring(slash + 1);
      }
    }
    int end = 0;
    while (end < s.length()) {
      char c = s.charAt(end);
      if ((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')) end++;
      else break;
    }
    return end > 0 ? s.substring(0, end) : "";
  }

  public static String normalizeName(String raw) {
    if (raw == null) return "";
    StringBuilder sb = new StringBuilder(raw.length());
    for (int i = 0; i < raw.length(); i++) {
      char c = raw.charAt(i);
      if (c == '\u00A7' && i + 1 < raw.length()) {
        i++;
        continue;
      }
      switch (c) {
        case '\u1D00': sb.append('a'); break;
        case '\u0299': sb.append('b'); break;
        case '\u1D04': sb.append('c'); break;
        case '\u1D05': sb.append('d'); break;
        case '\u1D07': sb.append('e'); break;
        case '\uA730': sb.append('f'); break;
        case '\u0262': sb.append('g'); break;
        case '\u029C': sb.append('h'); break;
        case '\u026A': sb.append('i'); break;
        case '\u1D0A': sb.append('j'); break;
        case '\u1D0B': sb.append('k'); break;
        case '\u029F': sb.append('l'); break;
        case '\u1D0D': sb.append('m'); break;
        case '\u0274': sb.append('n'); break;
        case '\u1D0F': sb.append('o'); break;
        case '\u1D18': sb.append('p'); break;
        case '\u0280': sb.append('r'); break;
        case '\uA731': sb.append('s'); break;
        case '\u1D1B': sb.append('t'); break;
        case '\u1D1C': sb.append('u'); break;
        case '\u1D20': sb.append('v'); break;
        case '\u1D21': sb.append('w'); break;
        case '\u028F': sb.append('y'); break;
        case '\u1D22': sb.append('z'); break;
        default: sb.append(Character.toLowerCase(c)); break;
      }
    }
    return sb.toString();
  }
}
