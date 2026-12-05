package dev.nightclient.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Architectural ratchet guards that prevent new hardcoding and duplication from entering the
 * codebase. Allowlists and ceilings below shrink monotonically toward 0 as each refactoring phase
 * lands and must never be increased.
 */
class ArchitectureGuardTest {

  private static final Path ROOT = locateRepoRoot();

  /**
   * Legacy modules that still have hand-written {@code column (if = "module.id=...")} overrides in
   * {@code default.nc}. New modules MUST be declared via {@code catalog.json} and MUST NOT be
   * added here.
   */
  private static final Set<String> LEGACY_CUSTOM_MODULE_CARDS =
      Collections.unmodifiableSet(new LinkedHashSet<String>(Arrays.asList(
          "crosshair",
          "waypoints",
          "replay",
          "tooltips",
          "minimap",
          "worldMap",
          "soundControl",
          "tapeMouse",
          "nametags",
          "viewmodel")));

  /** Ceiling for core UI-engine {@code action} primitives in SkinView (all feature actions live in UiActionRegistry). */
  private static final int MAX_SKINVIEW_ACTION_BRANCHES = 22;

  /** Ceiling for repeated {@code theme.mode=='custom'} ternaries in default theme skins. */
  private static final int MAX_THEME_MODE_TERNARIES = 14;

  /** Zero files outside MapSettingsFormModel may define duplicated MapSettings option arrays. */
  private static final Set<String> LEGACY_MAP_OPTION_ARRAY_FILES = Collections.emptySet();

  private static Path locateRepoRoot() {
    Path dir = Path.of("").toAbsolutePath().normalize();
    while (dir != null) {
      if (Files.isDirectory(dir.resolve("modules")) && Files.isDirectory(dir.resolve("themes"))) {
        return dir;
      }
      dir = dir.getParent();
    }
    throw new IllegalStateException("Could not locate NightClient repository root");
  }

  private static String readUtf8(Path path) throws IOException {
    return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
  }

  @Test
  void defaultThemeFilesStaySingleSourceWithZeroMirrors() throws IOException {
    Path themeDir = ROOT.resolve("themes/default");
    Path coreSkinDir = ROOT.resolve("modules/core/src/main/resources/assets/nightclient/skins");
    for (String file : new String[] {"default.nc", "controls.nc", "hud.nc", "theme-defaults.nc"}) {
      Path canonical = themeDir.resolve(file);
      assertTrue(Files.isRegularFile(canonical), "Missing canonical theme file: " + canonical);
      Path mirror = coreSkinDir.resolve(file);
      assertFalse(Files.exists(mirror),
          "Duplicate theme mirror found at " + mirror
              + ". Edit only " + canonical + " (packaged automatically by Gradle processResources).");
    }
  }

  @Test
  void noNewHardcodedModuleCardsInDefaultTheme() throws IOException {
    String source = readUtf8(ROOT.resolve("themes/default/default.nc"));
    Pattern colPattern =
        Pattern.compile("column\\s*\\([^)]*if\\s*=\\s*\"module\\.id=([a-zA-Z0-9_]+)\"");
    Matcher matcher = colPattern.matcher(source);
    List<String> unauthorized = new ArrayList<String>();
    while (matcher.find()) {
      String moduleId = matcher.group(1);
      if (!LEGACY_CUSTOM_MODULE_CARDS.contains(moduleId)) {
        unauthorized.add(moduleId);
      }
    }
    assertTrue(unauthorized.isEmpty(),
        "New hardcoded module card(s) added to default.nc: " + unauthorized
            + ". Define module controls declaratively in catalog.json instead.");
  }

  @Test
  void skinViewHardcodedActionBranchesDoNotGrow() throws IOException {
    String source =
        readUtf8(ROOT.resolve("modules/ui/src/main/java/dev/nightclient/ui/skin/SkinView.java"));
    Pattern actionPattern = Pattern.compile(
        "(?:if|else\\s+if)\\s*\\([^)]*(?:\\.equals\\(action\\)|action\\.startsWith\\()");
    Matcher matcher = actionPattern.matcher(source);
    int count = 0;
    while (matcher.find()) count++;
    assertTrue(count <= MAX_SKINVIEW_ACTION_BRANCHES,
        "Hardcoded action branches in SkinView grew from ceiling " + MAX_SKINVIEW_ACTION_BRANCHES
            + " to " + count + ". Register new actions via UiActionRegistry instead.");
  }

  @Test
  void themeModeTernaryDuplicationDoesNotGrow() throws IOException {
    Pattern ternary = Pattern.compile("theme\\.mode=='custom'");
    int count = 0;
    for (String file : new String[] {"default.nc", "controls.nc", "hud.nc"}) {
      Matcher matcher = ternary.matcher(readUtf8(ROOT.resolve("themes/default").resolve(file)));
      while (matcher.find()) count++;
    }
    assertTrue(count <= MAX_THEME_MODE_TERNARIES,
        "Duplicated theme.mode=='custom' ternaries grew from ceiling " + MAX_THEME_MODE_TERNARIES
            + " to " + count + ". Use semantic theme tokens instead.");
  }

  @Test
  void menuControllerDelegatesHudLookupToRegistry() throws IOException {
    String source = readUtf8(
        ROOT.resolve("modules/ui/src/main/java/dev/nightclient/ui/MenuController.java"));
    Matcher panelMatch = Pattern
        .compile("private\\s+Settings\\.Panel\\s+panel\\(String\\s+id\\)\\s*\\{(.*?)\\n\\s*\\}",
            Pattern.DOTALL)
        .matcher(source);
    assertTrue(panelMatch.find(), "Expected MenuController.panel(String) method");
    assertFalse(panelMatch.group(1).contains(".equals(id)"),
        "MenuController.panel(id) must delegate to HudWidgetRegistry instead of hardcoding IDs");
  }

  @Test
  void noNewDuplicatedMapSettingsOptionArrays() throws IOException {
    Pattern dupMarker = Pattern.compile(
        "private static final (?:String\\[\\] RELIEF_STYLES|int\\[\\] PALETTE)");
    List<String> found = new ArrayList<String>();
    for (String rel : new String[] {
        "modules/platform/src/templates/NightMapSettingsScreen.java.tpl",
        "modules/platform/src/templates/NightWaypointsScreen.java.tpl"}) {
      Path p = ROOT.resolve(rel);
      if (Files.isRegularFile(p) && dupMarker.matcher(readUtf8(p)).find()) {
        found.add(rel);
      }
    }
    for (String rel : found) {
      assertTrue(LEGACY_MAP_OPTION_ARRAY_FILES.contains(rel),
          "Unauthorized duplicated screen model table in " + rel
              + ". Share via dev.nightclient.ui.form.* models instead.");
    }
  }
}
