package dev.nightclient.ui.action.handlers;

import dev.nightclient.ui.action.UiActionRegistry;
import dev.nightclient.ui.action.UiFeatureModule;
import java.util.Map;

/**
 * Self-contained UI action handler for the cosmetics wardrobe and 3D preview controls
 * ({@code cosmetics-*} actions).
 */
public final class CosmeticsUiActions implements UiFeatureModule {

  @Override
  public String id() {
    return "cosmetics";
  }

  @Override
  public void registerActions(UiActionRegistry registry) {
    registry
        .register("cosmetics-open", (a, arg, ctx) -> {
          ctx.openCosmeticsPage();
          return true;
        })
        .register("cosmetics-close", (a, arg, ctx) -> {
          ctx.closeCosmeticsPage();
          return true;
        })
        .register("cosmetics-reset", (a, arg, ctx) -> {
          ctx.resetPreviewCamera();
          return true;
        })
        .register("cosmetics-auto", (a, arg, ctx) -> {
          ctx.togglePreviewAuto();
          return true;
        })
        .registerPrefix("cosmetics-cape-select:", (a, arg, ctx) -> {
          ctx.actions().selectOfficialCape(arg);
          return true;
        })
        .register("cosmetics-cape-reset", (a, arg, ctx) -> {
          ctx.actions().resetCapeToAccount();
          return true;
        })
        .register("cosmetics-cape-none", (a, arg, ctx) -> {
          ctx.actions().disableCape();
          return true;
        })
        .register("cosmetics-cape-browse", (a, arg, ctx) -> {
          ctx.actions().browseCustomCape();
          return true;
        })
        .register("cosmetics-cape-path", (a, arg, ctx) -> {
          ctx.actions().applyCustomCapePath(uiStr(ctx.uiState(), "cosmeticsCapePathDraft"));
          return true;
        })
        .register("cosmetics-skin-nick", (a, arg, ctx) -> {
          ctx.actions().applySkinNickname(uiStr(ctx.uiState(), "cosmeticsNickDraft"));
          return true;
        })
        .register("cosmetics-skin-browse", (a, arg, ctx) -> {
          ctx.actions().browseCustomSkin();
          return true;
        })
        .register("cosmetics-skin-path", (a, arg, ctx) -> {
          ctx.actions().applyCustomSkinPath(uiStr(ctx.uiState(), "cosmeticsSkinPathDraft"));
          return true;
        })
        .register("cosmetics-skin-reset", (a, arg, ctx) -> {
          ctx.actions().resetSkinToAccount();
          ctx.uiState().put("cosmeticsNickDraft", "");
          return true;
        })
        .registerPrefix("cosmetics-skin-model:", (a, arg, ctx) -> {
          ctx.actions().setCosmeticsSkinModel(arg);
          return true;
        })
        .registerPrefix("cosmetics-weapon-select:", (a, arg, ctx) -> {
          ctx.actions().selectBuiltinWeapon(arg);
          return true;
        })
        .registerPrefix("cosmetics-weapon-material:", (a, arg, ctx) -> {
          ctx.actions().selectWeaponMaterial(arg);
          return true;
        })
        .register("cosmetics-weapon-reset", (a, arg, ctx) -> {
          ctx.actions().resetWeaponCosmetic();
          return true;
        })
        .register("cosmetics-weapon-browse", (a, arg, ctx) -> {
          ctx.actions().browseCustomWeapon();
          return true;
        })
        .register("cosmetics-weapon-path", (a, arg, ctx) -> {
          ctx.actions().applyCustomWeaponPath(uiStr(ctx.uiState(), "cosmeticsWeaponPathDraft"));
          return true;
        })
        .registerPrefix("cosmetics-weapon-target:", (a, arg, ctx) -> {
          ctx.actions().setCosmeticsWeaponTarget(arg);
          return true;
        })
        .registerPrefix("cosmetics-weapon-color:", (a, arg, ctx) -> {
          ctx.actions().setCosmeticsWeaponColor(parseHexColor(arg, 0xff38bdf8));
          return true;
        })
        .registerPrefix("cosmetics-armor-select:", (a, arg, ctx) -> {
          ctx.actions().selectBuiltinArmor(arg);
          return true;
        })
        .register("cosmetics-armor-reset", (a, arg, ctx) -> {
          ctx.actions().resetArmorCosmetic();
          return true;
        })
        .register("cosmetics-armor-browse", (a, arg, ctx) -> {
          ctx.actions().browseCustomArmor();
          return true;
        })
        .register("cosmetics-armor-path", (a, arg, ctx) -> {
          ctx.actions().applyCustomArmorPath(uiStr(ctx.uiState(), "cosmeticsArmorPathDraft"));
          return true;
        })
        .registerPrefix("cosmetics-armor-trigger:", (a, arg, ctx) -> {
          ctx.actions().setCosmeticsArmorTrigger(arg);
          return true;
        })
        .registerPrefix("cosmetics-armor-color:", (a, arg, ctx) -> {
          ctx.actions().setCosmeticsArmorColor(parseHexColor(arg, 0xff38bdf8));
          return true;
        })
        .registerPrefix("cosmetics-sphere-select:", (a, arg, ctx) -> {
          ctx.actions().selectCosmeticsSphere(arg);
          return true;
        })
        .registerPrefix("cosmetics-sphere-toggle:", (a, arg, ctx) -> {
          ctx.actions().toggleCosmeticsSphere(arg);
          return true;
        })
        .register("cosmetics-spheres-enable-all", (a, arg, ctx) -> {
          ctx.actions().enableAllCosmeticsSpheres();
          return true;
        })
        .register("cosmetics-spheres-disable-all", (a, arg, ctx) -> {
          ctx.actions().disableAllCosmeticsSpheres();
          return true;
        })
        .register("cosmetics-sphere-browse", (a, arg, ctx) -> {
          ctx.actions().browseCustomSphere();
          return true;
        })
        .register("cosmetics-sphere-path", (a, arg, ctx) -> {
          ctx.actions().applyCustomSpherePath(uiStr(ctx.uiState(), "cosmeticsSpherePathDraft"));
          return true;
        })
        .register("cosmetics-sphere-reset-model", (a, arg, ctx) -> {
          ctx.actions().resetCustomSphereModel();
          ctx.uiState().put("cosmeticsSpherePathDraft", "");
          return true;
        });
  }

  private static String uiStr(Map<String, Object> ui, String key) {
    return String.valueOf(ui.get(key));
  }

  private static int parseHexColor(String raw, int fallback) {
    if (raw == null) return fallback;
    String s = raw.trim();
    if (s.startsWith("#")) s = s.substring(1);
    try {
      if (s.length() == 6) return 0xff000000 | Integer.parseInt(s, 16);
      if (s.length() == 8) return (int) Long.parseLong(s, 16);
    } catch (NumberFormatException ignored) {
    }
    return fallback;
  }
}
