package dev.nightclient.runtime;

import dev.nightclient.api.PotionView;
import dev.nightclient.config.Settings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class PotionHudLogic {
  static final float PERMANENT_SECONDS = 36000f;

  private PotionHudLogic() {}

  public static boolean isPermanent(PotionView potion) {
    return potion != null && (potion.durationSeconds < 0f || potion.durationSeconds >= PERMANENT_SECONDS);
  }

  public static List<PotionView> visible(Settings.Potions cfg, List<PotionView> potions) {
    if (potions == null || potions.isEmpty()) return Collections.emptyList();
    if (cfg == null || !cfg.hidePermanent) return potions;
    List<PotionView> result = null;
    for (int i = 0; i < potions.size(); i++) {
      PotionView potion = potions.get(i);
      if (isPermanent(potion)) {
        if (result == null) result = new ArrayList<PotionView>(potions.subList(0, i));
      } else if (result != null) {
        result.add(potion);
      }
    }
    if (result == null) return potions;
    return result.isEmpty() ? Collections.<PotionView>emptyList() : Collections.unmodifiableList(result);
  }
}
