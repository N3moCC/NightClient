package dev.nightclient.runtime;

import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.Settings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SoundControlLogic {
  public static final List<String> POPULAR_BLOCKS = Settings.SoundControl.POPULAR_BLOCKS;

  private SoundControlLogic() {}

  public static final class SoundReplacement {
    public final String soundId;
    public final float volume;
    public final float pitch;

    public SoundReplacement(String soundId, float volume, float pitch) {
      this.soundId = soundId;
      this.volume = volume;
      this.pitch = pitch;
    }
  }

  public static final class Mp3Playback {
    public final String filePath;
    public final float volume;
    public final float pitch;
    public final boolean explosion;

    public Mp3Playback(String filePath, float volume, float pitch, boolean explosion) {
      this.filePath = filePath;
      this.volume = volume;
      this.pitch = pitch;
      this.explosion = explosion;
    }
  }

  public static final class MentionToast {
    public final String senderHint;
    public final String snippet;
    public final long createdNanos;

    public MentionToast(String senderHint, String snippet, long createdNanos) {
      this.senderHint = senderHint == null ? "" : senderHint;
      this.snippet = snippet == null ? "" : snippet;
      this.createdNanos = createdNanos;
    }
  }

  public static String normalizeBlockQuery(String raw) {
    return Settings.SoundControl.normalizeBlockQuery(raw);
  }

  public static String displayBlockName(String blockId, boolean ru) {
    return Settings.SoundControl.displayBlockName(blockId, ru);
  }

  public static String resolvePresetSoundId(String preset, String customId) {
    if ("custom".equals(preset)) {
      if (customId == null || customId.trim().isEmpty()) return "minecraft:block.note_block.pling";
      String c = customId.trim().toLowerCase(Locale.ROOT);
      return c.indexOf(':') >= 0 ? c : ("minecraft:" + c);
    }
    if ("amethyst".equals(preset)) return "minecraft:block.amethyst_block.chime";
    if ("anvil".equals(preset)) return "minecraft:block.anvil.land";
    if ("bell".equals(preset)) return "minecraft:block.bell.use";
    if ("warden_sonic".equals(preset)) return "minecraft:entity.warden.sonic_boom";
    if ("thunder".equals(preset)) return "minecraft:entity.lightning_bolt.thunder";
    if ("trident".equals(preset)) return "minecraft:item.trident.thunder";
    if ("experience".equals(preset)) return "minecraft:entity.experience_orb.pickup";
    if ("chime".equals(preset)) return "minecraft:block.note_block.chime";
    if ("levelup".equals(preset)) return "minecraft:entity.player.levelup";
    if ("bass".equals(preset)) return "minecraft:block.note_block.bass";
    return "minecraft:block.note_block.pling";
  }

  public static Mp3Playback resolveCustomTntMp3(Settings.SoundControl cfg, String soundId) {
    if (FeaturePolicy.isBlocked("soundControl") || cfg == null || !cfg.enabled || !cfg.customTnt || soundId == null) return null;
    String s = normalizeSoundPath(soundId);
    if ("entity.tnt.primed".equals(s) || "entity.creeper.primed".equals(s)) {
      if ("mp3".equals(cfg.tntFusePreset) && cfg.tntFuseMp3 != null
          && !cfg.tntFuseMp3.trim().isEmpty()) {
        return new Mp3Playback(cfg.tntFuseMp3.trim(), cfg.tntVolume, cfg.tntPitch, false);
      }
      return null;
    }
    if (isCustomTntExplosionSound(s)) {
      if ("mp3".equals(cfg.tntExplodePreset) && cfg.tntExplodeMp3 != null
          && !cfg.tntExplodeMp3.trim().isEmpty()) {
        return new Mp3Playback(
            cfg.tntExplodeMp3.trim(), cfg.tntVolume * cfg.explosionVolume, cfg.tntPitch, true);
      }
      return null;
    }
    return null;
  }

  public static SoundReplacement resolveCustomTntReplacement(
      Settings.SoundControl cfg, String soundId) {
    if (FeaturePolicy.isBlocked("soundControl") || cfg == null || !cfg.enabled || !cfg.customTnt || soundId == null) return null;
    String s = normalizeSoundPath(soundId);
    if ("entity.tnt.primed".equals(s) || "entity.creeper.primed".equals(s)) {
      if ("vanilla".equals(cfg.tntFusePreset) || "mp3".equals(cfg.tntFusePreset)) return null;
      String target = resolvePresetSoundId(cfg.tntFusePreset, cfg.customTntSoundId);
      return new SoundReplacement(target, cfg.tntVolume, cfg.tntPitch);
    }
    if (isCustomTntExplosionSound(s)) {
      if ("vanilla".equals(cfg.tntExplodePreset) || "mute".equals(cfg.tntExplodePreset)
          || "mp3".equals(cfg.tntExplodePreset))
        return null;
      String target = resolvePresetSoundId(cfg.tntExplodePreset, cfg.customTntSoundId);
      return new SoundReplacement(
          target, cfg.tntVolume * cfg.explosionVolume, Math.max(0.5f, cfg.tntPitch * 0.85f));
    }
    return null;
  }

  private static boolean isCustomTntExplosionSound(String soundPath) {
    return soundPath.startsWith("entity.generic.explode")
        || soundPath.startsWith("entity.dragon_fireball.explode");
  }

  public static float computeVolumeMultiplier(
      Settings.SoundControl cfg, String soundId, String worldBlockPath) {
    return computeVolumeMultiplier(cfg, soundId, worldBlockPath, true);
  }

  public static float computeVolumeMultiplier(
      Settings.SoundControl cfg, String soundId, String worldBlockPath, boolean allowMp3Mute) {
    if (FeaturePolicy.isBlocked("soundControl") || cfg == null || !cfg.enabled || soundId == null || soundId.isEmpty()) return 1.0f;
    String s = normalizeSoundPath(soundId);
    float mult = 1.0f;

    if (allowMp3Mute && resolveCustomTntMp3(cfg, soundId) != null) {
      return 0.0f;
    }

    if (s.contains("explode") || s.equals("item.mace.smash_ground_heavy")) {
      if (cfg.customTnt && "mute".equals(cfg.tntExplodePreset) && isCustomTntExplosionSound(s)) {
        return 0.0f;
      }
      mult *= cfg.explosionVolume;
    }

    if (s.equals("item.totem.use")) {
      mult *= cfg.totemVolume;
    }

    if (s.startsWith("weather.") || s.startsWith("entity.lightning_bolt.")) {
      mult *= cfg.weatherVolume;
    }

    if (s.startsWith("block.portal.") || s.startsWith("block.end_portal")
        || s.startsWith("block.beacon.") || s.startsWith("block.conduit.")) {
      mult *= cfg.portalBeaconVolume;
    }

    if (cfg.muteBlocks && cfg.mutedBlocks != null && !cfg.mutedBlocks.isEmpty()) {
      if (isActionSelectedForSound(cfg, s)
          && matchesMutedBlock(cfg.mutedBlocks, s, worldBlockPath)) {
        mult *= cfg.blockVolume;
      }
    }

    return Math.max(0.0f, mult);
  }

  static boolean isActionSelectedForSound(Settings.SoundControl cfg, String soundPath) {
    if (soundPath.endsWith(".step") || soundPath.endsWith(".fall") || soundPath.endsWith(".land")) {
      return cfg.filterStep;
    }
    if (soundPath.endsWith(".break") || soundPath.endsWith(".shatter")) {
      return cfg.filterBreak;
    }
    if (soundPath.endsWith(".place")) {
      return cfg.filterPlace;
    }
    return cfg.filterHit;
  }

  static boolean matchesMutedBlock(
      List<String> mutedBlocks, String soundPath, String worldBlockPath) {
    if (!soundPath.startsWith("block.") && !soundPath.startsWith("liquid.")) {
      return false;
    }
    String cleanBlock = worldBlockPath == null ? "" : normalizeBlockQuery(worldBlockPath);
    for (int i = 0; i < mutedBlocks.size(); i++) {
      String target = mutedBlocks.get(i);
      if (target == null || target.isEmpty()) continue;
      if (!cleanBlock.isEmpty() && blockMatchesTarget(cleanBlock, target)) {
        return true;
      }
      if (soundMatchesTarget(soundPath, target, cleanBlock)) {
        return true;
      }
    }
    return false;
  }

  private static boolean blockMatchesTarget(String actualBlock, String target) {
    if (actualBlock.equals(target)) return true;
    if ("shulker_box".equals(target) && actualBlock.endsWith("shulker_box")) return true;
    if ("glass".equals(target) && actualBlock.contains("glass")) return true;
    if ("anvil".equals(target) && actualBlock.endsWith("anvil")) return true;
    if ("piston".equals(target) && actualBlock.contains("piston")) return true;
    if ("chest".equals(target) && ("chest".equals(actualBlock) || "trapped_chest".equals(actualBlock)))
      return true;
    if ((target.endsWith("_door") || "door".equals(target)) && actualBlock.endsWith("_door"))
      return true;
    if ((target.endsWith("_trapdoor") || "trapdoor".equals(target))
        && actualBlock.endsWith("_trapdoor"))
      return true;
    if ((target.endsWith("_planks") || "planks".equals(target)) && actualBlock.endsWith("_planks"))
      return true;
    if (target.endsWith("_wool") && actualBlock.endsWith("_wool")) return true;
    return false;
  }

  private static boolean soundMatchesTarget(String soundPath, String target, String cleanBlock) {
    if (!soundPath.startsWith("block.") && !soundPath.startsWith("liquid.")) return false;
    if (soundPath.startsWith("block." + target + ".")) return true;
    if ((target.endsWith("_wool") || "wool".equals(target)) && soundPath.startsWith("block.wool."))
      return true;
    if (cleanBlock.isEmpty() && (target.endsWith("_planks") || "planks".equals(target))
        && soundPath.startsWith("block.wood."))
      return true;
    if ("nether_portal".equals(target) && soundPath.startsWith("block.portal.")) return true;
    if ("piston".equals(target) && soundPath.startsWith("block.piston.")) return true;
    if ("sticky_piston".equals(target) && soundPath.startsWith("block.piston.")) return true;
    if ("amethyst_block".equals(target) && soundPath.startsWith("block.amethyst")) return true;
    if ("sculk_sensor".equals(target) && soundPath.startsWith("block.sculk")) return true;
    if ("cobweb".equals(target) && soundPath.startsWith("block.cobweb")) return true;
    if ("water".equals(target)
        && (soundPath.startsWith("block.water.") || soundPath.startsWith("liquid.water")))
      return true;
    if ("lava".equals(target)
        && (soundPath.startsWith("block.lava.") || soundPath.startsWith("liquid.lava")))
      return true;
    if ((target.endsWith("_door") || "door".equals(target))
        && (soundPath.startsWith("block.wooden_door.") || soundPath.startsWith("block.iron_door.")
            || soundPath.startsWith("block.copper_door.")
            || soundPath.startsWith("block.cherry_wood_door.")
            || soundPath.startsWith("block.bamboo_wood_door.")
            || soundPath.startsWith("block.nether_wood_door."))) {
      return true;
    }
    if ((target.endsWith("_trapdoor") || "trapdoor".equals(target))
        && soundPath.contains("trapdoor.")) {
      return true;
    }
    return false;
  }

  public static boolean isTntCountdownTick(int fuseTicks) {
    return fuseTicks == 30 || fuseTicks == 22 || fuseTicks == 15 || fuseTicks == 10
        || fuseTicks == 6 || fuseTicks == 3 || fuseTicks == 1;
  }

  public static float tntCountdownPitch(int fuseTicks) {
    float t = 1.0f - Math.max(0.0f, Math.min(1.0f, fuseTicks / 30.0f));
    return 1.10f + t * 0.85f;
  }

  public static boolean matchesChatMention(
      String rawMessage, String ownNick, String customKeywordsCsv) {
    if (rawMessage == null || rawMessage.isEmpty()) return false;
    String clean = stripLeadingTimestamp(stripFormatting(rawMessage).trim());
    if (clean.isEmpty()) return false;

    String nick = ownNick == null ? "" : ownNick.trim();
    int dmOutcome = classifyDirectMessage(clean, nick);
    if (dmOutcome < 0) return false;
    if (dmOutcome > 0) return true;

    String body = clean;
    int sep = findChatAuthorSeparator(clean, nick);
    if (sep > 0) {
      String header = clean.substring(0, sep);
      if (!nick.isEmpty() && containsWholeTokenIgnoreCase(header, nick)) {
        return false;
      }
      body = clean.substring(sep + 1).trim();
    } else if (!nick.isEmpty() && looksLikeOwnUnseparatedPrefix(clean, nick)) {
      return false;
    }

    if (!nick.isEmpty() && containsWholeTokenIgnoreCase(body, nick)) {
      return true;
    }

    if (customKeywordsCsv != null && !customKeywordsCsv.trim().isEmpty()) {
      String[] parts = customKeywordsCsv.split("[,;]+");
      String lowerBody = body.toLowerCase(Locale.ROOT);
      for (int i = 0; i < parts.length; i++) {
        String kw = parts[i].trim().toLowerCase(Locale.ROOT);
        if (kw.length() >= 2 && lowerBody.contains(kw)) {
          return true;
        }
      }
    }
    return false;
  }

  public static String extractOutgoingChatBody(String rawInput) {
    if (rawInput == null) return "";
    String trimmed = rawInput.trim();
    if (trimmed.isEmpty()) return "";
    if (trimmed.startsWith("/")) {
      int sp = trimmed.indexOf(' ');
      if (sp <= 1) return "";
      String cmd = trimmed.substring(1, sp).toLowerCase(Locale.ROOT);
      int colon = cmd.lastIndexOf(':');
      if (colon >= 0) cmd = cmd.substring(colon + 1);
      String rest = trimmed.substring(sp + 1).trim();
      if (rest.isEmpty()) return "";
      if ("m".equals(cmd) || "msg".equals(cmd) || "w".equals(cmd) || "tell".equals(cmd)
          || "whisper".equals(cmd) || "pm".equals(cmd) || "dm".equals(cmd)
          || "em".equals(cmd) || "emsg".equals(cmd) || "ew".equals(cmd)
          || "etell".equals(cmd) || "ewhisper".equals(cmd) || "epm".equals(cmd)) {
        int msgStart = rest.indexOf(' ');
        if (msgStart <= 0) return "";
        return normalizeEchoText(stripOutgoingFormatting(rest.substring(msgStart + 1)));
      }
      if ("clan".equals(cmd) || "party".equals(cmd) || "guild".equals(cmd)) {
        int subEnd = rest.indexOf(' ');
        if (subEnd > 0) {
          String sub = rest.substring(0, subEnd).toLowerCase(Locale.ROOT);
          if ("chat".equals(sub) || "c".equals(sub)) {
            return normalizeEchoText(stripOutgoingFormatting(rest.substring(subEnd + 1)));
          }
        }
        return normalizeEchoText(stripOutgoingFormatting(rest));
      }
      if ("r".equals(cmd) || "reply".equals(cmd) || "er".equals(cmd) || "ereply".equals(cmd)
          || "g".equals(cmd) || "global".equals(cmd) || "gc".equals(cmd)
          || "l".equals(cmd) || "local".equals(cmd) || "lc".equals(cmd)
          || "c".equals(cmd) || "cc".equals(cmd) || "clanchat".equals(cmd)
          || "p".equals(cmd) || "pc".equals(cmd) || "sc".equals(cmd)
          || "tc".equals(cmd) || "ac".equals(cmd) || "bc".equals(cmd)
          || "t".equals(cmd) || "trade".equals(cmd) || "a".equals(cmd) || "s".equals(cmd)
          || "me".equals(cmd) || "say".equals(cmd) || "shout".equals(cmd)) {
        if ("l".equals(cmd) && rest.indexOf(' ') < 0) return "";
        return normalizeEchoText(stripOutgoingFormatting(rest));
      }
      return "";
    }
    char first = trimmed.charAt(0);
    if (first == '!') {
      String afterBang = trimmed.substring(1).trim();
      if (!afterBang.isEmpty()) return normalizeEchoText(stripOutgoingFormatting(afterBang));
    } else if ((first == '#' || first == '@' || first == '$' || first == '%')
        && trimmed.length() > 1 && trimmed.charAt(1) != first) {
      String afterPrefix = trimmed.substring(1).trim();
      if (!afterPrefix.isEmpty()) return normalizeEchoText(stripOutgoingFormatting(afterPrefix));
    }
    return normalizeEchoText(stripOutgoingFormatting(trimmed));
  }

  public static boolean isOwnOutgoingEcho(
      String rawIncoming, String ownNick, String outgoingBody) {
    if (rawIncoming == null || outgoingBody == null || outgoingBody.isEmpty()) return false;
    String clean = stripLeadingTimestamp(stripFormatting(rawIncoming).trim());
    if (clean.isEmpty()) return false;
    String normIncoming = normalizeEchoText(clean);
    if (normIncoming.isEmpty()) return false;
    if (normIncoming.equals(outgoingBody)) return true;
    if (!normIncoming.endsWith(outgoingBody)) return false;
    int prefixEnd = normIncoming.length() - outgoingBody.length();
    if (prefixEnd > 0 && isNickChar(normIncoming.charAt(prefixEnd - 1))) return false;
    String prefix = normIncoming.substring(0, prefixEnd).trim();
    if (prefix.isEmpty()) return true;
    String nick = ownNick == null ? "" : ownNick.trim();
    int dmOutcome = classifyDirectMessage(clean, nick);
    if (dmOutcome < 0) return true;
    if (dmOutcome > 0) return false;
    if (nick.isEmpty()) return false;
    int sep = findChatAuthorSeparator(clean, nick);
    if (sep > 0) {
      String header = clean.substring(0, sep);
      if (containsWholeTokenIgnoreCase(header, nick)) return true;
      return hasOwnAuthorBeforeTrailingFormatSeparator(prefix, nick);
    }
    return isOwnUnseparatedAuthorPrefix(prefix, nick);
  }

  private static boolean hasOwnAuthorBeforeTrailingFormatSeparator(String prefix, String ownNick) {
    int end = prefix.length();
    while (end > 0 && Character.isWhitespace(prefix.charAt(end - 1))) end--;
    if (end <= 0) return false;
    char sep = prefix.charAt(end - 1);
    boolean isFormatSep = isStrongSeparator(sep)
        || sep == '|' || sep == '┃' || sep == '│' || sep == '—' || sep == '–'
        || sep == '•' || sep == '·' || (sep >= '\uE000' && sep <= '\uF8FF');
    if (!isFormatSep) return false;
    end--;
    while (end > 0) {
      while (end > 0 && Character.isWhitespace(prefix.charAt(end - 1))) end--;
      if (end <= 0) break;
      char c = prefix.charAt(end - 1);
      if (c == ']' || c == ')' || c == '}') {
        char open = c == ']' ? '[' : c == ')' ? '(' : '{';
        int openIdx = prefix.lastIndexOf(open, end - 2);
        if (openIdx >= 0) {
          end = openIdx;
          continue;
        }
      }
      if (!isNickChar(c)) {
        end--;
        continue;
      }
      break;
    }
    if (end <= 0) return false;
    int tokStart = end;
    while (tokStart > 0 && isNickChar(prefix.charAt(tokStart - 1))) tokStart--;
    if (tokStart > 0 && prefix.charAt(tokStart - 1) == '@') return false;
    String token = prefix.substring(tokStart, end);
    return token.equalsIgnoreCase(ownNick);
  }

  private static boolean isOwnUnseparatedAuthorPrefix(String prefix, String ownNick) {
    int idx = skipLeadingDecorations(prefix, 0, true);
    if (idx < 0 || idx >= prefix.length()) return false;
    int end = idx + ownNick.length();
    if (end > prefix.length()) return false;
    if (!prefix.regionMatches(true, idx, ownNick, 0, ownNick.length())) return false;
    if (end < prefix.length() && isNickChar(prefix.charAt(end))) return false;
    int tailStart = skipLeadingDecorations(prefix, end, false);
    if (tailStart < 0) return false;
    for (int i = tailStart; i < prefix.length(); i++) {
      if (isNickChar(prefix.charAt(i))) return false;
    }
    return true;
  }

  private static String stripOutgoingFormatting(String s) {
    return dev.nightclient.api.FormattedText.stripFormattingAndAmpersand(s);
  }

  private static String normalizeEchoText(String value) {
    if (value == null || value.isEmpty()) return "";
    StringBuilder out = new StringBuilder(value.length());
    boolean space = true;
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      if (Character.isWhitespace(c)) {
        if (!space) {
          out.append(' ');
          space = true;
        }
      } else {
        out.append(Character.toLowerCase(c));
        space = false;
      }
    }
    int len = out.length();
    if (len > 0 && out.charAt(len - 1) == ' ') out.setLength(len - 1);
    return out.toString();
  }

  private static String stripLeadingTimestamp(String s) {
    int i = 0;
    int len = s.length();
    while (i < len) {
      while (i < len && Character.isWhitespace(s.charAt(i))) i++;
      if (i >= len) break;
      int next = matchTimestampAt(s, i);
      if (next > i) {
        i = next;
        continue;
      }
      break;
    }
    return i > 0 ? s.substring(i).trim() : s;
  }

  private static int matchTimestampAt(String s, int start) {
    int len = s.length();
    int i = start;
    char close = 0;
    if (i < len && (s.charAt(i) == '[' || s.charAt(i) == '(')) {
      close = s.charAt(i) == '[' ? ']' : ')';
      i++;
    }
    int d1 = countDigits(s, i);
    if (d1 < 1 || d1 > 2) return start;
    i += d1;
    if (i >= len || s.charAt(i) != ':') return start;
    i++;
    int d2 = countDigits(s, i);
    if (d2 != 2) return start;
    i += d2;
    if (i < len && s.charAt(i) == ':') {
      int d3 = countDigits(s, i + 1);
      if (d3 != 2) return start;
      i += 1 + d3;
    }
    if (close != 0) {
      if (i >= len || s.charAt(i) != close) return start;
      i++;
    } else if (i < len && !Character.isWhitespace(s.charAt(i))) {
      return start;
    }
    return i;
  }

  private static int countDigits(String s, int idx) {
    int n = 0;
    while (idx + n < s.length() && s.charAt(idx + n) >= '0' && s.charAt(idx + n) <= '9') n++;
    return n;
  }

  private static int classifyDirectMessage(String clean, String ownNick) {
    int scanLimit = Math.min(clean.length(), 110);
    String prefix = clean.substring(0, scanLimit);
    String lower = prefix.toLowerCase(Locale.ROOT);

    if (lower.startsWith("you whisper to ") || lower.startsWith("вы шепчете ")) {
      return -1;
    }
    int whispersIdx = lower.indexOf(" whispers to you:");
    if (whispersIdx > 0) {
      String sender = lower.substring(0, whispersIdx);
      return (!ownNick.isEmpty() && containsWholeTokenIgnoreCase(sender, ownNick)) ? -1 : 1;
    }
    int ruWhisperIdx = lower.indexOf(" шепчет вам:");
    if (ruWhisperIdx > 0) {
      String sender = lower.substring(0, ruWhisperIdx);
      return (!ownNick.isEmpty() && containsWholeTokenIgnoreCase(sender, ownNick)) ? -1 : 1;
    }

    int arrowPos = -1;
    int arrowLen = 0;
    boolean arrowAmbiguous = false;
    boolean inBracket = false;
    boolean seenWordOutside = false;
    int bracketStart = -1;
    int bracketEnd = -1;
    int segStart = 0;
    for (int i = 0; i < scanLimit; i++) {
      char c = prefix.charAt(i);
      if (c == '[' || c == '(') {
        inBracket = true;
        bracketStart = i;
        continue;
      }
      if (c == ']' || c == ')') {
        if (arrowPos >= 0 && bracketEnd < 0 && arrowPos > bracketStart) {
          bracketEnd = i;
          break;
        }
        inBracket = false;
        bracketStart = -1;
        continue;
      }
      if (!inBracket && isNickChar(c)) {
        seenWordOutside = true;
      }
      if (arrowPos < 0) {
        if (c == '-' && i + 1 < scanLimit && prefix.charAt(i + 1) == '>') {
          arrowPos = i;
          arrowLen = 2;
        } else if (c == '→' || c == '➡'
            || (inBracket && (c == '➝' || c == '⇨' || c == '➔' || c == '➜' || c == '»'))) {
          arrowPos = i;
          arrowLen = 1;
        } else if (!inBracket && seenWordOutside
            && ((c == ':' && !isTimeColon(prefix, i))
                || (isStrongSeparator(c) && !(c == '>' && i > 0 && prefix.charAt(i - 1) == '-')))) {
          String before = prefix.substring(segStart, i);
          if (isChannelOrPrefixSegment(before, ownNick)) {
            segStart = i + 1;
            seenWordOutside = false;
            continue;
          }
          if (c == '»' || c == '➔' || c == '⇨' || c == '➜' || c == '➝') {
            int colonAfter = prefix.indexOf(':', i + 1);
            if (colonAfter > i + 1 && !isTimeColon(prefix, colonAfter)) {
              arrowPos = i;
              arrowLen = 1;
              arrowAmbiguous = true;
              bracketEnd = colonAfter;
              break;
            }
          }
          break;
        }
      } else if (!inBracket && (c == ':' || c == '»' || c == '⇨' || c == '➔' || c == '➜')) {
        bracketEnd = i;
        break;
      }
    }
    if (arrowPos > 0) {
      int leftStart = (bracketStart >= 0 && bracketStart < arrowPos) ? bracketStart + 1 : segStart;
      int rightEnd = bracketEnd > arrowPos ? bracketEnd : scanLimit;
      if (bracketEnd < 0) {
        int colonAfter = prefix.indexOf(':', arrowPos + arrowLen);
        if (colonAfter > arrowPos + arrowLen && !isTimeColon(prefix, colonAfter)) {
          rightEnd = colonAfter;
        } else if (arrowLen == 1) {
          rightEnd = -1;
        }
      }
      if (rightEnd > arrowPos + arrowLen) {
        String sender = stripLeadingBrackets(prefix.substring(leftStart, arrowPos)).trim();
        String recipient = prefix.substring(arrowPos + arrowLen, rightEnd).trim();
        boolean senderIsSelf = isSelfActor(sender, ownNick);
        boolean recipientIsSelf = arrowAmbiguous
            ? isSelfPronoun(recipient)
            : isSelfRecipient(recipient, ownNick);
        if (senderIsSelf) return -1;
        if (recipientIsSelf) return 1;
      }
    }

    int sep = findChatAuthorSeparator(clean, ownNick);
    if (sep > 0) {
      String header = clean.substring(0, sep);
      String strippedHeader = stripLeadingBrackets(header).trim();
      String lowerHeader = strippedHeader.toLowerCase(Locale.ROOT);
      if (lowerHeader.startsWith("кому ") || lowerHeader.startsWith("для ")
          || lowerHeader.startsWith("to ")) {
        return -1;
      }
      if (lowerHeader.startsWith("от ") || lowerHeader.startsWith("from ")) {
        String sender = strippedHeader.substring(strippedHeader.indexOf(' ') + 1);
        return (!ownNick.isEmpty() && containsWholeTokenIgnoreCase(sender, ownNick)) ? -1 : 1;
      }
    }
    return 0;
  }

  private static String stripLeadingBrackets(String s) {
    int i = 0;
    int len = s.length();
    while (i < len) {
      while (i < len && Character.isWhitespace(s.charAt(i))) i++;
      if (i < len && (s.charAt(i) == '[' || s.charAt(i) == '(' || s.charAt(i) == '{')) {
        char close = s.charAt(i) == '[' ? ']' : s.charAt(i) == '(' ? ')' : '}';
        int end = s.indexOf(close, i + 1);
        if (end > i) {
          i = end + 1;
          continue;
        }
      }
      break;
    }
    return s.substring(i);
  }

  private static int skipLeadingDecorations(String s, int start, boolean stopAtAtSign) {
    int i = Math.max(0, start);
    int len = s.length();
    while (i < len) {
      char c = s.charAt(i);
      if (Character.isWhitespace(c)) {
        i++;
        continue;
      }
      if (c == '[' || c == '(' || c == '{') {
        char close = c == '[' ? ']' : c == '(' ? ')' : '}';
        int end = s.indexOf(close, i + 1);
        if (end > i) {
          i = end + 1;
          continue;
        }
      }
      if (isNickChar(c)) {
        return i;
      }
      if (stopAtAtSign && (c == '@' || c == ',')) {
        return -1;
      }
      i++;
    }
    return i;
  }

  private static boolean isSelfActor(String text, String ownNick) {
    if (text == null || text.isEmpty()) return false;
    if (!ownNick.isEmpty() && containsWholeTokenIgnoreCase(text, ownNick)) return true;
    return containsWholeTokenIgnoreCase(text, "я")
        || containsWholeTokenIgnoreCase(text, "вы")
        || containsWholeTokenIgnoreCase(text, "me")
        || containsWholeTokenIgnoreCase(text, "you");
  }

  private static boolean isSelfPronoun(String text) {
    if (text == null || text.isEmpty()) return false;
    return containsWholeTokenIgnoreCase(text, "я")
        || containsWholeTokenIgnoreCase(text, "мне")
        || containsWholeTokenIgnoreCase(text, "вам")
        || containsWholeTokenIgnoreCase(text, "вы")
        || containsWholeTokenIgnoreCase(text, "me")
        || containsWholeTokenIgnoreCase(text, "you");
  }

  private static boolean isSelfRecipient(String text, String ownNick) {
    if (text == null || text.isEmpty()) return false;
    if (!ownNick.isEmpty() && containsWholeTokenIgnoreCase(text, ownNick)) return true;
    return isSelfPronoun(text);
  }

  private static boolean looksLikeOwnUnseparatedPrefix(String clean, String ownNick) {
    int idx = skipLeadingDecorations(clean, 0, true);
    if (idx < 0 || idx >= clean.length()) return false;
    int end = idx + ownNick.length();
    if (end > clean.length()) return false;
    if (!clean.regionMatches(true, idx, ownNick, 0, ownNick.length())) return false;
    if (end < clean.length() && isNickChar(clean.charAt(end))) return false;
    if (end < clean.length() && Character.isWhitespace(clean.charAt(end))) {
      String after = clean.substring(end).trim();
      if (!after.isEmpty() && !containsWholeTokenIgnoreCase(after, ownNick)) {
        return true;
      }
    }
    return false;
  }

  private static int findChatAuthorSeparator(String clean, String ownNick) {
    int limit = Math.min(clean.length(), 128);
    int bracketDepth = 0;
    int segStart = 0;
    boolean seenWordOutsideBrackets = false;
    boolean justClosedBracket = false;
    int firstWeak = -1;
    int firstPua = -1;

    for (int i = 0; i < limit; i++) {
      char c = clean.charAt(i);
      if (c == '[' || c == '(' || c == '{') {
        bracketDepth++;
        justClosedBracket = false;
        continue;
      }
      if ((c == ']' || c == ')' || c == '}') && bracketDepth > 0) {
        bracketDepth--;
        justClosedBracket = bracketDepth == 0;
        continue;
      }
      if (bracketDepth > 0) continue;

      if (isNickChar(c)) {
        seenWordOutsideBrackets = true;
        justClosedBracket = false;
        continue;
      }

      boolean isColonSep = c == ':' && !isTimeColon(clean, i)
          && (seenWordOutsideBrackets || justClosedBracket);
      boolean isStrongSep = isStrongSeparator(c) && seenWordOutsideBrackets
          && !(c == '>' && i > 0 && clean.charAt(i - 1) == '-');
      if (isColonSep || isStrongSep) {
        String seg = clean.substring(segStart, i);
        if (isChannelOrPrefixSegment(seg, ownNick)
            && hasLaterAuthorSeparator(clean, i + 1, limit, ownNick)) {
          segStart = i + 1;
          seenWordOutsideBrackets = false;
          justClosedBracket = false;
          firstWeak = -1;
          firstPua = -1;
          continue;
        }
        return i;
      }
      if (seenWordOutsideBrackets && firstWeak < 0 && isWeakSeparator(clean, i)) {
        firstWeak = i;
      }
      if (seenWordOutsideBrackets && firstPua < 0 && isPuaSeparator(clean, i)) {
        firstPua = i;
      }
      if (!Character.isWhitespace(c)) {
        justClosedBracket = false;
      }
    }
    if (firstWeak >= 0) {
      int weakPos = firstWeak;
      int weakSegStart = segStart;
      while (weakPos >= 0) {
        String seg = clean.substring(weakSegStart, weakPos);
        if (isChannelOrPrefixSegment(seg, ownNick)) {
          int nextWeak = findNextWeakOrPuaSeparator(clean, weakPos + 1, limit);
          if (nextWeak > weakPos
              && looksLikeAuthorSegment(clean.substring(weakPos + 1, nextWeak), ownNick)) {
            weakSegStart = weakPos + 1;
            weakPos = nextWeak;
            continue;
          }
        }
        return weakPos;
      }
    }
    return firstPua;
  }

  private static boolean hasLaterAuthorSeparator(
      String clean, int from, int limit, String ownNick) {
    int bracketDepth = 0;
    boolean seenWord = false;
    boolean justClosed = false;
    int firstWeak = -1;
    int firstPua = -1;
    for (int i = from; i < limit; i++) {
      char c = clean.charAt(i);
      if (c == '[' || c == '(' || c == '{') {
        bracketDepth++;
        justClosed = false;
        continue;
      }
      if ((c == ']' || c == ')' || c == '}') && bracketDepth > 0) {
        bracketDepth--;
        justClosed = bracketDepth == 0;
        continue;
      }
      if (bracketDepth > 0) continue;
      if (isNickChar(c)) {
        seenWord = true;
        justClosed = false;
        continue;
      }
      boolean isColonSep = c == ':' && !isTimeColon(clean, i) && (seenWord || justClosed);
      boolean isStrongSep = isStrongSeparator(c) && seenWord
          && !(c == '>' && i > 0 && clean.charAt(i - 1) == '-');
      if (isColonSep || isStrongSep) {
        String between = clean.substring(from, i);
        if (looksLikeAuthorSegment(between, ownNick)) return true;
        if (isChannelOrPrefixSegment(between, ownNick)) {
          return hasLaterAuthorSeparator(clean, i + 1, limit, ownNick);
        }
        return false;
      }
      if (seenWord && firstWeak < 0 && isWeakSeparator(clean, i)) firstWeak = i;
      if (seenWord && firstPua < 0 && isPuaSeparator(clean, i)) firstPua = i;
      if (!Character.isWhitespace(c)) justClosed = false;
    }
    int fallback = firstWeak >= 0 ? firstWeak : firstPua;
    return fallback > from && looksLikeAuthorSegment(clean.substring(from, fallback), ownNick);
  }

  private static int findNextWeakOrPuaSeparator(String clean, int from, int limit) {
    int bracketDepth = 0;
    boolean seenWord = false;
    for (int i = from; i < limit; i++) {
      char c = clean.charAt(i);
      if (c == '[' || c == '(' || c == '{') {
        bracketDepth++;
        continue;
      }
      if ((c == ']' || c == ')' || c == '}') && bracketDepth > 0) {
        bracketDepth--;
        continue;
      }
      if (bracketDepth > 0) continue;
      if (isNickChar(c)) {
        seenWord = true;
        continue;
      }
      if (seenWord && (isWeakSeparator(clean, i) || isPuaSeparator(clean, i))) {
        return i;
      }
    }
    return -1;
  }

  private static boolean isChannelOrPrefixSegment(String segment, String ownNick) {
    if (segment == null) return false;
    if (!ownNick.isEmpty() && containsWholeTokenIgnoreCase(segment, ownNick)) return false;
    List<String> words = extractUnbracketedWords(segment);
    if (words == null) return false;
    if (words.isEmpty()) return true;
    if (words.size() > 2) return false;
    for (int i = 0; i < words.size(); i++) {
      if (!isChannelPrefixToken(words.get(i))) return false;
    }
    return true;
  }

  private static boolean looksLikeAuthorSegment(String segment, String ownNick) {
    if (segment == null || segment.length() > 64) return false;
    List<String> words = extractUnbracketedWords(segment);
    if (words == null) return false;
    if (words.isEmpty()) {
      return !ownNick.isEmpty() && containsWholeTokenIgnoreCase(segment, ownNick);
    }
    if (words.size() == 1) {
      String w = words.get(0);
      return !w.isEmpty() && w.length() <= 24;
    }
    if (words.size() == 2) {
      return (isChannelPrefixToken(words.get(0)) || isRankPrefixToken(words.get(0)))
          && words.get(1).length() <= 24;
    }
    return false;
  }

  private static List<String> extractUnbracketedWords(String segment) {
    List<String> words = new ArrayList<String>(3);
    int bracketDepth = 0;
    int len = segment.length();
    int i = 0;
    while (i < len) {
      char c = segment.charAt(i);
      if (c == '[' || c == '(' || c == '{') {
        bracketDepth++;
        i++;
        continue;
      }
      if ((c == ']' || c == ')' || c == '}') && bracketDepth > 0) {
        bracketDepth--;
        i++;
        continue;
      }
      if (bracketDepth > 0) {
        i++;
        continue;
      }
      if (c == ',' || c == '?' || c == '!' || c == ';') {
        return null;
      }
      if (isNickChar(c)) {
        int start = i;
        while (i < len && isNickChar(segment.charAt(i))) i++;
        words.add(segment.substring(start, i));
        continue;
      }
      i++;
    }
    return words;
  }

  private static boolean isChannelPrefixToken(String token) {
    if (token == null || token.isEmpty()) return false;
    String lower = token.toLowerCase(Locale.ROOT);
    boolean allDigits = true;
    for (int i = 0; i < lower.length(); i++) {
      char c = lower.charAt(i);
      if (c < '0' || c > '9') {
        allDigits = false;
        break;
      }
    }
    if (allDigits) return true;
    if (lower.length() == 1) {
      return "g".equals(lower) || "l".equals(lower) || "c".equals(lower) || "p".equals(lower)
          || "a".equals(lower) || "t".equals(lower) || "s".equals(lower) || "w".equals(lower)
          || "m".equals(lower) || "r".equals(lower)
          || "г".equals(lower) || "л".equals(lower) || "к".equals(lower) || "т".equals(lower)
          || "м".equals(lower) || "п".equals(lower) || "а".equals(lower);
    }
    if (lower.length() == 2) {
      return "pm".equals(lower) || "dm".equals(lower) || "gc".equals(lower) || "lc".equals(lower)
          || "cc".equals(lower) || "sc".equals(lower) || "tc".equals(lower) || "ac".equals(lower)
          || "pc".equals(lower) || "wc".equals(lower) || "hw".equals(lower) || "лс".equals(lower)
          || "гч".equals(lower) || "лч".equals(lower) || "кч".equals(lower);
    }
    return "global".equals(lower) || "local".equals(lower) || "clan".equals(lower)
        || "party".equals(lower) || "trade".equals(lower) || "world".equals(lower)
        || "staff".equals(lower) || "chat".equals(lower) || "shout".equals(lower)
        || "ally".equals(lower) || "team".equals(lower) || "guild".equals(lower)
        || "faction".equals(lower) || "anarchy".equals(lower) || "msg".equals(lower)
        || "whisper".equals(lower)
        || "глобал".equals(lower) || "глобальный".equals(lower) || "локал".equals(lower)
        || "локальный".equals(lower) || "клан".equals(lower) || "клановый".equals(lower)
        || "пати".equals(lower) || "торг".equals(lower) || "торговый".equals(lower)
        || "мир".equals(lower) || "чат".equals(lower) || "анархия".equals(lower)
        || "соло".equals(lower) || "дуо".equals(lower) || "трио".equals(lower);
  }

  private static boolean isRankPrefixToken(String token) {
    if (token == null || token.isEmpty()) return false;
    String lower = token.toLowerCase(Locale.ROOT);
    return "vip".equals(lower) || "mvp".equals(lower) || "titan".equals(lower)
        || "legend".equals(lower) || "emperor".equals(lower) || "dragon".equals(lower)
        || "hero".equals(lower) || "king".equals(lower) || "lord".equals(lower)
        || "sponsor".equals(lower) || "owner".equals(lower) || "admin".equals(lower)
        || "mod".equals(lower) || "helper".equals(lower)
        || "игрок".equals(lower) || "вип".equals(lower) || "премиум".equals(lower)
        || "титан".equals(lower) || "легенда".equals(lower) || "император".equals(lower)
        || "дракон".equals(lower) || "глава".equals(lower) || "модер".equals(lower)
        || "админ".equals(lower) || "хелпер".equals(lower);
  }

  private static boolean isTimeColon(String s, int i) {
    return i > 0 && i + 1 < s.length()
        && Character.isDigit(s.charAt(i - 1))
        && Character.isDigit(s.charAt(i + 1));
  }

  private static boolean isStrongSeparator(char c) {
    return c == '>' || c == '»' || c == '›' || c == '➝' || c == '⇨' || c == '➔'
        || c == '➜' || c == '➤' || c == '▸' || c == '❯' || c == '⇒' || c == '→' || c == '➡'
        || c == '►' || c == '▹' || c == '▷' || c == '▻' || c == '≫' || c == '⟫' || c == '⟩'
        || c == '⟶' || c == '⟹' || c == '⇢' || c == '➣' || c == '➢' || c == '⟾';
  }

  private static boolean isWeakSeparator(String s, int i) {
    char c = s.charAt(i);
    if (c != '|' && c != '┃' && c != '│' && c != '—' && c != '–' && c != '-'
        && c != '•' && c != '·') return false;
    boolean spaceBefore = i > 0 && Character.isWhitespace(s.charAt(i - 1));
    boolean spaceAfter = i + 1 < s.length() && Character.isWhitespace(s.charAt(i + 1));
    if (c == '-' || c == '•' || c == '·') return spaceBefore && spaceAfter;
    return spaceAfter || spaceBefore;
  }

  private static boolean isPuaSeparator(String s, int i) {
    char c = s.charAt(i);
    if (c < '\uE000' || c > '\uF8FF') return false;
    boolean spaceBefore = i > 0 && Character.isWhitespace(s.charAt(i - 1));
    boolean spaceAfter = i + 1 < s.length() && Character.isWhitespace(s.charAt(i + 1));
    return spaceBefore && spaceAfter;
  }

  static boolean containsWholeTokenIgnoreCase(String text, String token) {
    if (text == null || token == null || token.isEmpty()) return false;
    String lowerText = text.toLowerCase(Locale.ROOT);
    String lowerToken = token.toLowerCase(Locale.ROOT);
    int idx = 0;
    while ((idx = lowerText.indexOf(lowerToken, idx)) >= 0) {
      boolean startOk = idx == 0 || !isNickChar(lowerText.charAt(idx - 1));
      int end = idx + lowerToken.length();
      boolean endOk = end >= lowerText.length() || !isNickChar(lowerText.charAt(end));
      if (startOk && endOk) return true;
      idx = idx + 1;
    }
    return false;
  }

  private static boolean isNickChar(char c) {
    return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_'
        || (c >= 'а' && c <= 'я') || (c >= 'А' && c <= 'Я') || c == 'ё' || c == 'Ё';
  }

  public static String stripFormatting(String s) {
    return dev.nightclient.api.FormattedText.stripFormatting(s);
  }

  private static String normalizeSoundPath(String soundId) {
    String s = soundId.trim().toLowerCase(Locale.ROOT);
    int colon = s.indexOf(':');
    return colon >= 0 ? s.substring(colon + 1) : s;
  }
}
