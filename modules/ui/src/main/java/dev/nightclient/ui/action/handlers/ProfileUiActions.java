package dev.nightclient.ui.action.handlers;

import dev.nightclient.ui.action.UiActionContext;
import dev.nightclient.ui.action.UiActionRegistry;
import dev.nightclient.ui.action.UiFeatureModule;
import java.util.Map;

/**
 * Self-contained UI action handler for profile management ({@code profile-*} actions).
 */
public final class ProfileUiActions implements UiFeatureModule {

  @Override
  public String id() {
    return "profiles";
  }

  @Override
  public void registerActions(UiActionRegistry registry) {
    registry
        .register("profile-save", (action, arg, ctx) -> {
          ctx.safeRun(() -> {
            String name = uiString(ctx.uiState(), "profileName", "").trim();
            if (name.isEmpty()) {
              throw new IllegalArgumentException(ctx.tr("ui.enter_a_profile_name"));
            }
            ctx.actions().saveProfile(name);
            ctx.activeProfileName(name);
            ctx.invalidateProfiles();
            ctx.notifyMessage(ctx.tr("ui.saved"));
          });
          return true;
        })
        .registerPrefix("profile-update:", (action, name, ctx) -> {
          ctx.safeRun(() -> {
            if (name.trim().isEmpty()) {
              throw new IllegalArgumentException(ctx.tr("ui.enter_a_profile_name"));
            }
            ctx.actions().saveProfile(name);
            ctx.activeProfileName(name);
            ctx.uiState().put("profileName", name);
            ctx.invalidateProfiles();
            ctx.notifyMessage(ctx.tr("ui.profile_updated"));
          });
          return true;
        })
        .registerPrefix("profile-rename-open:", (action, name, ctx) -> {
          ctx.uiState().put("deleteProfile", "");
          ctx.uiState().put("profileRenameTarget", name);
          ctx.uiState().put("profileRenameDraft", name);
          return true;
        })
        .register("profile-rename-cancel", (action, arg, ctx) -> {
          ctx.uiState().put("profileRenameTarget", "");
          ctx.uiState().put("profileRenameDraft", "");
          return true;
        })
        .register("profile-rename-apply", (action, arg, ctx) -> {
          ctx.safeRun(() -> {
            Map<String, Object> ui = ctx.uiState();
            String oldName = uiString(ui, "profileRenameTarget", "").trim();
            String newName = uiString(ui, "profileRenameDraft", "").trim();
            if (oldName.isEmpty() || newName.isEmpty()) {
              throw new IllegalArgumentException(ctx.tr("ui.enter_a_profile_name"));
            }
            if (!oldName.equals(newName)) {
              ctx.actions().renameProfile(oldName, newName);
              if (oldName.equals(ctx.activeProfileName())) ctx.activeProfileName(newName);
              if (oldName.equals(uiString(ui, "profileName", ""))) ui.put("profileName", newName);
              ctx.invalidateProfiles();
            }
            ui.put("profileRenameTarget", "");
            ui.put("profileRenameDraft", "");
            ctx.notifyMessage(ctx.tr("ui.profile_renamed"));
          });
          return true;
        })
        .registerPrefix("profile-load:", (action, name, ctx) -> {
          ctx.safeRun(() -> {
            ctx.actions().checkpoint();
            ctx.actions().loadProfile(name);
            ctx.activeProfileName(name);
            ctx.uiState().put("profileName", name);
            ctx.uiState().put("deleteProfile", "");
            ctx.notifyMessage(ctx.tr("ui.profile_applied"));
          });
          return true;
        })
        .registerPrefix("profile-delete:", (action, name, ctx) -> {
          ctx.uiState().put("deleteProfile", name);
          return true;
        })
        .register("profile-delete-confirm", (action, arg, ctx) -> {
          ctx.safeRun(() -> {
            String target = uiString(ctx.uiState(), "deleteProfile", "");
            ctx.actions().deleteProfile(target);
            if (target.equals(ctx.activeProfileName())) ctx.activeProfileName("");
            ctx.invalidateProfiles();
            ctx.uiState().put("deleteProfile", "");
          });
          return true;
        })
        .register("profile-delete-cancel", (action, arg, ctx) -> {
          ctx.uiState().put("deleteProfile", "");
          return true;
        })
        .register("profile-export", (action, arg, ctx) -> {
          ctx.safeRun(() -> {
            ctx.actions().clipboard(ctx.actions().exportProfile());
            ctx.notifyMessage(ctx.tr("ui.copied"));
          });
          return true;
        })
        .register("profile-import", (action, arg, ctx) -> {
          ctx.safeRun(() -> {
            ctx.actions().checkpoint();
            ctx.actions().importProfile(ctx.actions().clipboard());
            ctx.activeProfileName("");
            ctx.notifyMessage(ctx.tr("ui.applied"));
          });
          return true;
        });
  }

  private static String uiString(Map<String, Object> ui, String key, String fallback) {
    Object value = ui.get(key);
    return value == null ? fallback : String.valueOf(value);
  }
}
