package dev.nightclient.ui.action.handlers;

import dev.nightclient.config.Settings;
import dev.nightclient.i18n.I18n;
import dev.nightclient.ui.action.UiActionRegistry;
import dev.nightclient.ui.action.UiFeatureModule;
import java.util.List;

/**
 * Self-contained UI action handler for SoundControl, HolyWorld events, and top-level menu commands
 * ({@code sound-*}, {@code hw-event*}, {@code language}, {@code reset}, {@code undo},
 * {@code reload-skin}, {@code page:}).
 */
public final class SoundAndEventsUiActions implements UiFeatureModule {

  @Override
  public String id() {
    return "sound-and-events";
  }

  @Override
  public void registerActions(UiActionRegistry registry) {
    registry
        .register("hw-events-refresh", (a, arg, ctx) -> {
          ctx.actions().refreshHwEvents();
          ctx.notifyMessage(ctx.tr("hwEvents.refreshed"));
          return true;
        })
        .registerPrefix("hw-event-join:", (a, rawToken, ctx) -> {
          String token = rawToken.trim();
          if (!token.isEmpty() && ctx.actions().joinHwEvent(token)) {
            ctx.requestClose();
          }
          return true;
        })
        .register("sound-block-add-draft", (a, arg, ctx) -> {
          ctx.addSoundBlockFromDraft();
          return true;
        })
        .register("sound-block-add-crosshair", (a, arg, ctx) -> {
          String hit = Settings.SoundControl.normalizeBlockQuery(ctx.actions().crosshairBlockId());
          if (hit.isEmpty() || "air".equals(hit) || "cave_air".equals(hit) || "void_air".equals(hit)) {
            ctx.notifyMessage(ctx.tr("soundControl.no_crosshair_block"));
          } else {
            ctx.addSoundBlockId(hit);
          }
          return true;
        })
        .register("sound-block-clear", (a, arg, ctx) -> {
          Settings s = ctx.settings();
          if (s.soundControl != null && s.soundControl.mutedBlocks != null
              && !s.soundControl.mutedBlocks.isEmpty()) {
            ctx.actions().checkpoint();
            s.soundControl.mutedBlocks.clear();
            ctx.markChanged();
          }
          return true;
        })
        .registerPrefix("sound-block-toggle:", (a, arg, ctx) -> {
          ctx.toggleSoundBlockId(arg);
          return true;
        })
        .registerPrefix("sound-block-remove:", (a, arg, ctx) -> {
          ctx.removeSoundBlockId(arg);
          return true;
        })
        .register("sound-test-tnt", (a, arg, ctx) -> {
          ctx.actions().previewClientSound("tnt");
          return true;
        })
        .register("sound-tnt-fuse-mp3-browse", (a, arg, ctx) -> {
          ctx.actions().browseTntMp3(false);
          return true;
        })
        .register("sound-tnt-fuse-mp3-clear", (a, arg, ctx) -> {
          ctx.actions().clearTntMp3(false);
          return true;
        })
        .register("sound-tnt-explode-mp3-browse", (a, arg, ctx) -> {
          ctx.actions().browseTntMp3(true);
          return true;
        })
        .register("sound-tnt-explode-mp3-clear", (a, arg, ctx) -> {
          ctx.actions().clearTntMp3(true);
          return true;
        })
        .register("sound-test-mention", (a, arg, ctx) -> {
          ctx.actions().previewClientSound("mention");
          return true;
        })
        .register("sound-test-effect", (a, arg, ctx) -> {
          ctx.actions().previewClientSound("effect");
          return true;
        })
        .register("language", (a, arg, ctx) -> {
          ctx.actions().checkpoint();
          List<String> languages = I18n.languages();
          ctx.settings().language = languages.get(
              (languages.indexOf(I18n.language(ctx.settings().language)) + 1) % languages.size());
          ctx.refreshCatalog();
          ctx.markChanged();
          return true;
        })
        .register("reset", (a, arg, ctx) -> {
          ctx.actions().reset();
          return true;
        })
        .register("undo", (a, arg, ctx) -> {
          ctx.actions().undo();
          return true;
        })
        .register("reload-skin", (a, arg, ctx) -> {
          ctx.actions().reloadSkin();
          return true;
        })
        .registerPrefix("page:", (a, arg, ctx) -> {
          ctx.page(arg.length() <= 48 ? arg : arg.substring(0, 48));
          return true;
        });
  }
}
