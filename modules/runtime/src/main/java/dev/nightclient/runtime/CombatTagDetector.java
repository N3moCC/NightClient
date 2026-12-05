package dev.nightclient.runtime;

import dev.nightclient.config.CommandLayoutFix;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CombatTagDetector {
  private CombatTagDetector() {}

  public static final class CombatMatch {
    public static final CombatMatch NONE = new CombatMatch(false, -1);
    public final boolean active;
    public final int remainingSeconds;

    public CombatMatch(boolean active, int remainingSeconds) {
      this.active = active;
      this.remainingSeconds = remainingSeconds;
    }
  }

  public static final class CombatStatus {
    public static final CombatStatus NONE =
        new CombatStatus(false, -1, Float.POSITIVE_INFINITY, "");
    public final boolean active;
    public final int remainingSeconds;
    public final float blockedAgoSeconds;
    public final String blockedReason;

    public CombatStatus(
        boolean active, int remainingSeconds, float blockedAgoSeconds, String blockedReason) {
      this.active = active;
      this.remainingSeconds = remainingSeconds;
      this.blockedAgoSeconds = blockedAgoSeconds;
      this.blockedReason = blockedReason == null ? "" : blockedReason;
    }
  }

  private static final Pattern MM_SS =
      Pattern.compile("(?<!\\d:)\\b(\\d{1,2}):(\\d{2})\\b(?!:\\d)");
  private static final Pattern SEC_UNIT = Pattern.compile(
      "(?<![#№\\p{L}0-9])(?<!\\d[.,])(\\d{1,3})(?:[.,](\\d+))?"
          + "(?:"
          + "\\s*(?:сек(?:унд[аыу]?)?|sec(?:s|onds?)?)(?:\\.|(?![\\p{L}0-9]))"
          + "|\\s*s(?:\\.|(?![\\p{L}0-9]))"
          + "|с(?:\\.|(?![\\p{L}0-9]))"
          + "|\\s+с(?:\\.|(?![\\p{L}0-9]|\\s+(?!(?:осталось|до|left)(?![\\p{L}0-9]))[\\p{L}0-9]))"
          + ")",
      Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
  private static final Pattern BARE_NUM = Pattern.compile(
      "(?<![#№\\p{L}0-9])(?<!\\d[.,:])(\\d{1,3})(?:[.,](\\d+))?(?![\\p{L}0-9]|[.,:]\\d)");

  private static final Pattern CT_TOKEN = Pattern.compile(
      "(?:^|[\\s\\[\\(\\|•·:-])(?:кт|ct|pvp|пвп)(?:$|[\\s\\]\\)\\|•·:!-])",
      Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

  private static final Pattern PLAYER_CHAT_PREFIX = Pattern.compile(
      "^(?:"
          + "<[^>]{1,32}>\\s*"
          + "|\\[\\s*(?:g|l|г|л|global|local|глобал(?:ьный)?|локал(?:ьный)?|лс|pm|msg|clan|клан|party|пати|trade|торг(?:овый)?|vip|mvp|helper|mod(?:erator)?|admin(?:istrator)?|youtube(?:r)?|yt|tiktok|media)(?![\\p{L}0-9])[^\\]]*\\]\\s*"
          + "|[a-zA-Z0-9_]{3,16}\\s*(?:»|->|→)\\s*"
          + ")",
      Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

  private static final Pattern OWN_MOD_PREFIX = Pattern.compile(
      "^\\[(?:safe ct leave|pvp safe|nightclient|tapemouse)\\]",
      Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

  private static final Pattern PVP_BOSSBAR_PATTERN = Pattern.compile(
      "(?U)\\b(?:pvp|пвп)\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
  private static final Pattern DUEL_BOSSBAR_PATTERN = Pattern.compile("(?U)\\bдуэль\\b");
  private static final Pattern FINISHED_DUEL_BAR = Pattern.compile(
      "(?U)\\bдуэль\\b.*\\b(?:заверш[её]на|окончена|отмен[её]на)\\b");
  private static final Pattern NON_COMBAT_BOSS_BAR = Pattern.compile(
      "(?U)\\b(?:арен(?:а|ы|е|у)|arena|лобби|lobby|очеред[ьи]|queue|наблюдени[ея]"
          + "|наблюдател[ьяи]|spectat(?:or|ing)|реклама|advert(?:isement)?"
          + "|голосовани(?:е|ю|ем|и|й|я(?:м|ми|х)?)"
          + "|перезагрузк(?:а|и|е|у|ой|ою|ам|ами|ах)|перезагрузок)\\b");
  private static final Pattern INACTIVE_BOSS_BAR = Pattern.compile(
      "(?U)\\b(?:pvp|пвп|дуэль)\\b[\\s:—–-]+(?:(?:has|is)\\s+)?(?:"
          + "включ[её]н[оа]?|выключ[её]н[оа]?|отключ[её]н[оа]?|on|off|enabled|disabled"
          + "|открыт[оа]?|заверш[её]н[оа]?|окончен[оа]?|отмен[её]н[оа]?|ended|over|cancelled|canceled"
          + "|начн[её]тся|starts?\\s+in)\\b");
  private static final Pattern FIRST_INT = Pattern.compile("(\\d+)");
  public static final CombatMatch DUEL_BOSS_BAR = new CombatMatch(true, -1);

  private static final Pattern PVP_SAFE_COMMAND = Pattern.compile(
      "^(?:hub|an|anarchy|grief|limbo|logout|lobby)(?:[-_]?\\d+)?$");
  private static final Pattern HOLYWORLD_TRANSFER_COMMAND = Pattern.compile(
      "^(?:lt|lite|lanarchy)(?:[-_]?\\d+)?$");

  private static final Pattern COMBAT_BLOCKED_CMD = Pattern.compile(
      "^/(?:hub|an|lt|grief|limbo|logout|lobby|рги|фт|де|пкшуа|дшьищ|дщпщге|дщиин)(?:[-_]?\\d+)?(?:\\s|$)",
      Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

  private static final String[] COMBAT_END_PHRASES = {
      "no longer in combat",
      "not in combat",
      "out of combat",
      "left combat",
      "combat ended",
      "combat expired",
      "combat over",
      "safe to log out",
      "you can now log out",
      "больше не в бою",
      "не в бою",
      "вышли из боя",
      "вышел из боя",
      "вышли из режима боя",
      "вышел из режима боя",
      "вы вышли из режима pvp",
      "вы вышли из режима пвп",
      "pvp окончено",
      "пвп окончено",
      "бой окончен",
      "бой завершен",
      "бой завершён",
      "режим боя окончен",
      "режим боя заверш",
      "кт окончен",
      "кт закончил",
      "можете выходить",
      "можно выходить"
  };

  private static final String[] STRONG_CT_PHRASES = {
      "вы в бою",
      "вы в режиме боя",
      "вы вошли в режим pvp",
      "вы вошли в режим пвп",
      "режим боя",
      "до конца боя",
      "не выходите",
      "не покидайте",
      "выход = смерть",
      "выход - смерть",
      "антирелог",
      "antirelog",
      "combatlog",
      "combat tag",
      "combat-tag",
      "in combat",
      "combat timer",
      "combat mode",
      "do not log out",
      "don't log out",
      "don't leave",
      "do not leave",
      "pvp mode",
      "режим пвп",
      "пвп режим",
      "пвп таймер",
      "pvp timer"
  };

  private static final String[] SOFT_CT_PHRASES = {
      "в бою",
      "боя:",
      "бой:",
      "бой ",
      " боя",
      "combat:",
      "combat ",
      "pvp:",
      "пвп:",
      "кт:",
      "ct:"
  };

  private static final String[] FALSE_POSITIVE_WORDS = {
      "босс",
      "boss",
      "дракон",
      "dragon",
      "визер",
      "иссушитель",
      "wither",
      "рейд",
      "raid",
      "аирдроп",
      "airdrop",
      "мистик",
      "вулкан",
      "маяк",
      "ивент",
      "event",
      "кейс",
      "case",
      "аукцион",
      "auction",
      "голосовани",
      "перезагрузк",
      "рестарт",
      "restart"
  };

  private static final Set<String> BLOCKED_COMMANDS = new HashSet<String>(Arrays.asList(
      "hub",
      "lobby",
      "l",
      "leave",
      "quit",
      "exit",
      "disconnect",
      "reconnect",
      "server",
      "srv",
      "spawn",
      "sp",
      "home",
      "homes",
      "warp",
      "warps",
      "tpa",
      "tpaccept",
      "tpyes",
      "tp",
      "rtp",
      "wild",
      "suicide",
      "kill",
      "anarchy",
      "an",
      "lt",
      "grief",
      "limbo",
      "logout",
      "duel",
      "duels",
      "sw",
      "bw"));

  private static final Pattern NUMBERED_REALM_CMD =
      Pattern.compile("^(?:an|anarchy|lt|grief|lobby|hub|limbo|logout|srv|server)(?:[-_]?\\d+)?$");

  public static String stripFormatting(String raw) {
    return dev.nightclient.api.FormattedText.stripFormattingAndAmpersand(raw).trim();
  }

  public static boolean isCombatEndText(String raw) {
    String clean = stripFormatting(raw);
    if (clean.isEmpty()) return false;
    String lower = clean.toLowerCase(Locale.ROOT);
    if (OWN_MOD_PREFIX.matcher(lower).find()) return false;
    if (PLAYER_CHAT_PREFIX.matcher(clean).find()) return false;
    for (String ended : COMBAT_END_PHRASES) {
      if (lower.contains(ended)) return true;
    }
    return false;
  }

  public static CombatMatch parseCombatText(String raw) {
    String clean = stripFormatting(raw);
    if (clean.isEmpty()) return CombatMatch.NONE;
    String lower = clean.toLowerCase(Locale.ROOT);
    if (OWN_MOD_PREFIX.matcher(lower).find()) return CombatMatch.NONE;

    for (String ended : COMBAT_END_PHRASES) {
      if (lower.contains(ended)) return CombatMatch.NONE;
    }
    if (isExplicitZeroTime(lower)) return CombatMatch.NONE;

    for (String phrase : STRONG_CT_PHRASES) {
      if (lower.contains(phrase)) {
        return new CombatMatch(true, extractSeconds(lower));
      }
    }

    if (lower.contains("дуэль") && !lower.contains("заверш") && !lower.contains("оконч")) {
      return new CombatMatch(true, extractSeconds(lower));
    }

    for (String reject : FALSE_POSITIVE_WORDS) {
      if (lower.contains(reject)) return CombatMatch.NONE;
    }

    boolean matched = false;
    for (String phrase : SOFT_CT_PHRASES) {
      if (lower.contains(phrase)) {
        matched = true;
        break;
      }
    }
    if (!matched && CT_TOKEN.matcher(lower).find()) {
      int sec = extractSeconds(lower);
      if (sec > 0 || lower.contains("осталось") || lower.contains("left")
          || lower.contains("таймер") || lower.contains("timer")) {
        return new CombatMatch(true, sec);
      }
      return CombatMatch.NONE;
    }

    if (!matched) return CombatMatch.NONE;
    int sec = extractSeconds(lower);
    if (sec <= 0 && !lower.contains("в бою") && !lower.contains("осталось")
        && !lower.contains("left")) {
      return CombatMatch.NONE;
    }
    return new CombatMatch(true, sec);
  }

  public static CombatMatch parseScoreboardCombatText(String raw) {
    String clean = stripFormatting(raw);
    if (clean.isEmpty()) return CombatMatch.NONE;
    String lower = clean.toLowerCase(Locale.ROOT);
    if (OWN_MOD_PREFIX.matcher(lower).find()) return CombatMatch.NONE;
    for (String ended : COMBAT_END_PHRASES) {
      if (lower.contains(ended)) return CombatMatch.NONE;
    }
    if (isExplicitZeroTime(lower)) return CombatMatch.NONE;
    for (String reject : FALSE_POSITIVE_WORDS) {
      if (lower.contains(reject)) return CombatMatch.NONE;
    }
    int explicitSec = extractExplicitTimeSeconds(lower);
    for (String phrase : STRONG_CT_PHRASES) {
      if (lower.contains(phrase)) {
        if (explicitSec > 0) return new CombatMatch(true, explicitSec);
        int sec = extractSeconds(lower);
        if (sec > 0) return new CombatMatch(true, sec);
        if (lower.contains("вы в бою") || lower.contains("in combat")) {
          return new CombatMatch(true, -1);
        }
        return CombatMatch.NONE;
      }
    }
    if (explicitSec <= 0) return CombatMatch.NONE;
    for (String phrase : SOFT_CT_PHRASES) {
      if (lower.contains(phrase)) {
        return new CombatMatch(true, explicitSec);
      }
    }
    if (CT_TOKEN.matcher(lower).find()) {
      return new CombatMatch(true, explicitSec);
    }
    return CombatMatch.NONE;
  }

  public static CombatMatch parseChatCombatText(String raw) {
    String clean = stripFormatting(raw);
    if (clean.isEmpty()) return CombatMatch.NONE;
    String lower = clean.toLowerCase(Locale.ROOT);
    if (OWN_MOD_PREFIX.matcher(lower).find()) return CombatMatch.NONE;
    if (PLAYER_CHAT_PREFIX.matcher(clean).find()) return CombatMatch.NONE;
    for (String ended : COMBAT_END_PHRASES) {
      if (lower.contains(ended)) return CombatMatch.NONE;
    }
    if (isExplicitZeroTime(lower)) return CombatMatch.NONE;
    for (String reject : FALSE_POSITIVE_WORDS) {
      if (lower.contains(reject)) return CombatMatch.NONE;
    }
    for (String phrase : STRONG_CT_PHRASES) {
      if (lower.contains(phrase)) {
        return new CombatMatch(true, extractSeconds(lower));
      }
    }
    return CombatMatch.NONE;
  }

  public static int extractExplicitTimeSeconds(String lowerText) {
    if (lowerText == null || lowerText.isEmpty()) return -1;
    Matcher mmss = MM_SS.matcher(lowerText);
    while (mmss.find()) {
      try {
        int m = Integer.parseInt(mmss.group(1));
        int s = Integer.parseInt(mmss.group(2));
        int total = m * 60 + s;
        if (m >= 0 && m <= 5 && s >= 0 && s < 60 && total > 0) {
          return total;
        }
      } catch (NumberFormatException ignored) {
      }
    }
    Matcher sec = SEC_UNIT.matcher(lowerText);
    while (sec.find()) {
      try {
        int val = parseDecimalSeconds(sec.group(1), sec.group(2));
        if (val > 0 && val <= 300) return val;
      } catch (NumberFormatException ignored) {
      }
    }
    return -1;
  }

  private static boolean isExplicitZeroTime(String lowerText) {
    if (lowerText == null || lowerText.isEmpty()) return false;
    if (extractExplicitTimeSeconds(lowerText) > 0) return false;
    Matcher mmss = MM_SS.matcher(lowerText);
    while (mmss.find()) {
      try {
        int m = Integer.parseInt(mmss.group(1));
        int s = Integer.parseInt(mmss.group(2));
        if (m == 0 && s == 0) return true;
      } catch (NumberFormatException ignored) {
      }
    }
    Matcher sec = SEC_UNIT.matcher(lowerText);
    while (sec.find()) {
      try {
        if (parseDecimalSeconds(sec.group(1), sec.group(2)) == 0) return true;
      } catch (NumberFormatException ignored) {
      }
    }
    return false;
  }

  private static int parseDecimalSeconds(String intPart, String fracPart) {
    int val = Integer.parseInt(intPart);
    if (hasNonZeroDigit(fracPart)) {
      return val + 1;
    }
    return val;
  }

  private static boolean hasNonZeroDigit(String digits) {
    if (digits == null) return false;
    for (int i = 0; i < digits.length(); i++) {
      char c = digits.charAt(i);
      if (c >= '1' && c <= '9') return true;
    }
    return false;
  }

  public static int extractSeconds(String lowerText) {
    if (lowerText == null || lowerText.isEmpty()) return -1;
    int explicit = extractExplicitTimeSeconds(lowerText);
    if (explicit > 0) return explicit;
    if (isExplicitZeroTime(lowerText)) return -1;
    Matcher bare = BARE_NUM.matcher(lowerText);
    while (bare.find()) {
      try {
        int val = parseDecimalSeconds(bare.group(1), bare.group(2));
        if (val > 0 && val <= 180) return val;
      } catch (NumberFormatException ignored) {
      }
    }
    return -1;
  }

  public static String normalizeLeaveCommand(String raw) {
    if (raw == null) return "";
    String trimmed = raw.trim();
    if (trimmed.isEmpty()) return "";
    String candidate = trimmed;
    if (candidate.startsWith(".")) {
      candidate = "/" + candidate.substring(1);
    }
    if (candidate.startsWith("/")) {
      String fixed = CommandLayoutFix.fix(candidate);
      if (fixed != null && fixed.startsWith("/")) candidate = fixed;
      return candidate;
    }
    return "";
  }

  public static CombatMatch parseBossBarText(String raw) {
    String clean = stripFormatting(raw);
    if (isNonCombatBossBar(clean.toLowerCase(Locale.ROOT))) return CombatMatch.NONE;
    CombatMatch std = parseCombatText(clean);
    if (std.active) return std;
    if (PVP_BOSSBAR_PATTERN.matcher(clean).find()) {
      return pvpBossBarWithTime(clean, 300);
    }
    return CombatMatch.NONE;
  }

  public static CombatMatch parseLiveBossBar(String title) {
    String clean = stripFormatting(title);
    String lower = clean.toLowerCase(Locale.ROOT);
    if (isNonCombatBossBar(lower)) return CombatMatch.NONE;
    if (DUEL_BOSSBAR_PATTERN.matcher(lower).find()) return DUEL_BOSS_BAR;
    return PVP_BOSSBAR_PATTERN.matcher(clean).find()
        ? pvpBossBarWithTime(clean, Integer.MAX_VALUE) : CombatMatch.NONE;
  }

  private static boolean isNonCombatBossBar(String lower) {
    if (lower.isEmpty() || OWN_MOD_PREFIX.matcher(lower).find()
        || NON_COMBAT_BOSS_BAR.matcher(lower).find() || INACTIVE_BOSS_BAR.matcher(lower).find()
        || FINISHED_DUEL_BAR.matcher(lower).find()
        || isExplicitZeroTime(lower)) {
      return true;
    }
    for (String phrase : COMBAT_END_PHRASES) {
      if (lower.contains(phrase)) return true;
    }
    for (String word : FALSE_POSITIVE_WORDS) {
      if (containsBossBarWord(lower, word)) return true;
    }
    return false;
  }

  private static boolean containsBossBarWord(String text, String word) {
    for (int at = text.indexOf(word); at >= 0; at = text.indexOf(word, at + word.length())) {
      if ((at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1)))
          && (at + word.length() == text.length()
              || !Character.isLetterOrDigit(text.charAt(at + word.length())))) return true;
    }
    return false;
  }

  private static CombatMatch pvpBossBarWithTime(String clean, int maxSeconds) {
    Matcher number = FIRST_INT.matcher(clean);
    if (number.find()) {
      try {
        int seconds = Integer.parseInt(number.group(1));
        if (seconds > 0 && seconds <= maxSeconds) return new CombatMatch(true, seconds);
      } catch (NumberFormatException ignored) {
      }
    }
    return new CombatMatch(true, -1);
  }

  public static boolean isBossBarLeaveCommand(String raw) {
    String command = normalizeLeaveCommand(raw);
    return !command.isEmpty() && PVP_SAFE_COMMAND.matcher(leaveCommandName(command)).matches();
  }

  public static boolean isHolyWorldTransferCommand(String raw) {
    String command = normalizeLeaveCommand(raw);
    return !command.isEmpty()
        && HOLYWORLD_TRANSFER_COMMAND.matcher(leaveCommandName(command)).matches();
  }

  public static boolean isBlockedLeaveCommand(String raw) {
    if (raw == null) return false;
    String trimmed = raw.trim();
    if (COMBAT_BLOCKED_CMD.matcher(trimmed).find()) return true;
    String candidate = normalizeLeaveCommand(raw);
    if (!candidate.startsWith("/")) return false;
    if (COMBAT_BLOCKED_CMD.matcher(candidate).find()) return true;
    String cmd = leaveCommandName(candidate);
    return BLOCKED_COMMANDS.contains(cmd) || NUMBERED_REALM_CMD.matcher(cmd).matches();
  }

  private static String leaveCommandName(String command) {
    int end = 1;
    while (end < command.length() && !Character.isWhitespace(command.charAt(end))) end++;
    String name = command.substring(1, end).toLowerCase(Locale.ROOT);
    int colon = name.indexOf(':');
    return colon < 0 ? name : name.substring(colon + 1);
  }
}
