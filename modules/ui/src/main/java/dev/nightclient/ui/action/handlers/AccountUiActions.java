package dev.nightclient.ui.action.handlers;

import dev.nightclient.config.SavedAccount;
import dev.nightclient.config.Settings;
import dev.nightclient.ui.action.UiActionRegistry;
import dev.nightclient.ui.action.UiFeatureModule;

/**
 * Self-contained UI action handler for the account switcher ({@code account-*} actions).
 */
public final class AccountUiActions implements UiFeatureModule {

  @Override
  public String id() {
    return "accounts";
  }

  @Override
  public void registerActions(UiActionRegistry registry) {
    registry
        .register("account-manager-open", (a, arg, ctx) -> {
          Settings settings = ctx.settings();
          if (settings.accountSwitcher != null && "classic".equals(settings.accountSwitcher.layout)
              && ctx.actions().openVanillaAccountScreen()) {
            ctx.uiState().put("accountManager", "");
            ctx.clearStandaloneAccount();
            ctx.clearMenuFrameCache();
          } else {
            ctx.openAccountManager(false);
          }
          return true;
        })
        .register("account-manager-close", (a, arg, ctx) -> {
          ctx.closeAccountManager();
          return true;
        })
        .register("account-manager-noop", (a, arg, ctx) -> true)
        .register("account-layout-toggle", (a, arg, ctx) -> {
          Settings settings = ctx.settings();
          if (settings.accountSwitcher == null) {
            settings.accountSwitcher = new Settings.AccountSwitcher();
          }
          settings.accountSwitcher.layout =
              "classic".equals(settings.accountSwitcher.layout) ? "modern" : "classic";
          ctx.markChanged();
          if ("classic".equals(settings.accountSwitcher.layout)
              && ctx.actions().openVanillaAccountScreen()) {
            ctx.uiState().put("accountManager", "");
            ctx.clearStandaloneAccount();
            ctx.clearMenuFrameCache();
          }
          return true;
        })
        .register("account-layout-modern", (a, arg, ctx) -> {
          Settings settings = ctx.settings();
          if (settings.accountSwitcher == null) {
            settings.accountSwitcher = new Settings.AccountSwitcher();
          }
          settings.accountSwitcher.layout = "modern";
          ctx.markChanged();
          return true;
        })
        .register("account-layout-classic", (a, arg, ctx) -> {
          Settings settings = ctx.settings();
          if (settings.accountSwitcher == null) {
            settings.accountSwitcher = new Settings.AccountSwitcher();
          }
          settings.accountSwitcher.layout = "classic";
          ctx.markChanged();
          if (ctx.actions().openVanillaAccountScreen()) {
            ctx.uiState().put("accountManager", "");
            ctx.clearStandaloneAccount();
            ctx.clearMenuFrameCache();
          }
          return true;
        })
        .register("account-launcher-select", (a, arg, ctx) -> {
          ctx.actions().clearAccountError();
          ctx.uiState().put("accountSelectedId", "");
          return true;
        })
        .register("account-launcher-restore", (a, arg, ctx) -> {
          if (ctx.actions().restoreLauncherAccount()) {
            ctx.uiState().put("accountSelectedId", "");
            ctx.notifyMessage(ctx.tr("accounts.status.restored"));
            Settings settings = ctx.settings();
            if (ctx.isStandaloneAccount() && settings.accountSwitcher != null
                && settings.accountSwitcher.closeOnSwitch) {
              ctx.closeAccountManager();
            }
          }
          return true;
        })
        .register("account-reconnect", (a, arg, ctx) -> {
          String err = ctx.actions().reconnectCurrentServer();
          if (err != null && !err.isEmpty()) ctx.notifyMessage(ctx.tr(err));
          return true;
        })
        .register("account-create-open", (a, arg, ctx) -> {
          ctx.startAccountDraft(null);
          return true;
        })
        .register("account-random-nick", (a, arg, ctx) -> {
          ctx.actions().clearAccountError();
          String generated = ctx.actions().generateRandomAccountName();
          String mode = String.valueOf(ctx.uiState().get("accountManager"));
          if ("create".equals(mode) || "edit".equals(mode)) {
            ctx.uiState().put("accountDraftName", generated);
          } else {
            ctx.uiState().put("accountSearch", generated);
          }
          return true;
        })
        .register("account-quick-switch", (a, arg, ctx) -> {
          ctx.performQuickSwitchAccount();
          return true;
        })
        .register("account-switch-selected", (a, arg, ctx) -> {
          SavedAccount sel = ctx.selectedAccount();
          if (sel == null) {
            if (ctx.actions().restoreLauncherAccount()) {
              ctx.notifyMessage(ctx.tr("accounts.status.restored"));
              Settings settings = ctx.settings();
              if (ctx.isStandaloneAccount() && settings.accountSwitcher != null
                  && settings.accountSwitcher.closeOnSwitch) {
                ctx.closeAccountManager();
              }
            }
          } else {
            ctx.switchSavedAccount(sel.id);
          }
          return true;
        })
        .register("account-edit-selected", (a, arg, ctx) -> {
          SavedAccount sel = ctx.selectedAccount();
          if (sel != null) ctx.startAccountDraft(sel);
          return true;
        })
        .register("account-delete-selected", (a, arg, ctx) -> {
          SavedAccount sel = ctx.selectedAccount();
          if (sel != null && ctx.actions().deleteSavedAccount(sel.id)) {
            ctx.uiState().put("accountSelectedId", "");
          }
          return true;
        })
        .register("account-apply", (a, arg, ctx) -> {
          ctx.applyAccountDraft();
          return true;
        })
        .register("account-cancel", (a, arg, ctx) -> {
          ctx.actions().clearAccountError();
          String mode = String.valueOf(ctx.uiState().get("accountManager"));
          if ("create".equals(mode) || "edit".equals(mode)) {
            ctx.uiState().put("accountManager", "list");
            ctx.uiState().put("accountDraftId", "");
          } else {
            ctx.closeAccountManager();
          }
          return true;
        })
        .registerPrefix("account-select:", (a, id, ctx) -> {
          ctx.actions().clearAccountError();
          ctx.uiState().put("accountSelectedId", id);
          return true;
        })
        .registerPrefix("account-switch:", (a, id, ctx) -> {
          ctx.switchSavedAccount(id);
          return true;
        })
        .registerPrefix("account-pin:", (a, id, ctx) -> {
          ctx.actions().toggleAccountPin(id);
          return true;
        })
        .registerPrefix("account-edit:", (a, id, ctx) -> {
          SavedAccount target = ctx.savedAccountById(id);
          if (target != null) ctx.startAccountDraft(target);
          return true;
        })
        .registerPrefix("account-remove:", (a, id, ctx) -> {
          if (ctx.actions().deleteSavedAccount(id)) {
            if (id.equals(String.valueOf(ctx.uiState().get("accountSelectedId")))) {
              ctx.uiState().put("accountSelectedId", "");
            }
          }
          return true;
        })
        .registerPrefix("account-copy:", (a, id, ctx) -> {
          SavedAccount target = ctx.savedAccountById(id);
          if (target != null) {
            ctx.actions().clipboard(target.name);
            ctx.notifyMessage(ctx.tr("accounts.status.copied"));
          }
          return true;
        });
  }
}
