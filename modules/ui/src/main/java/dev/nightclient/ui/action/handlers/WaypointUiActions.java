package dev.nightclient.ui.action.handlers;

import dev.nightclient.config.Settings;
import dev.nightclient.config.Waypoint;
import dev.nightclient.ui.action.UiActionRegistry;
import dev.nightclient.ui.action.UiFeatureModule;
import java.util.Map;

/**
 * Self-contained UI action handler for the waypoint manager modal and tab ({@code waypoint-*}
 * actions).
 */
public final class WaypointUiActions implements UiFeatureModule {

  @Override
  public String id() {
    return "waypoints";
  }

  @Override
  public void registerActions(UiActionRegistry registry) {
    registry
        .register("waypoint-here", (a, arg, ctx) -> {
          ctx.safeRun(() -> {
            Settings settings = ctx.settings();
            int before = settings.waypoints.points != null ? settings.waypoints.points.size() : 0;
            if (!ctx.actions().waypointAddHere()) {
              throw new IllegalArgumentException(ctx.tr("waypoint.full"));
            }
            ctx.notifyMessage(ctx.tr("waypoint.added"));
            if (settings.waypoints.points != null && settings.waypoints.points.size() > before) {
              Waypoint added = settings.waypoints.points.get(settings.waypoints.points.size() - 1);
              Map<String, Object> ui = ctx.uiState();
              if (ctx.isWaypointReturnList() || "list".equals(ui.get("waypointManager"))) {
                ui.put("waypointManager", "list");
                ui.put("waypointDraftId", added.id);
              } else {
                ui.put("waypointDraftId", "");
              }
            }
          });
          return true;
        })
        .register("waypoint-manager-open", (a, arg, ctx) -> {
          ctx.setWaypointReturnList(true);
          Map<String, Object> ui = ctx.uiState();
          ui.put("waypointManager", "list");
          ui.put("waypointDeleteConfirm", false);
          ui.put("waypointDraftId", "");
          return true;
        })
        .register("waypoint-manager-close", (a, arg, ctx) -> {
          ctx.closeWaypointManager();
          return true;
        })
        .register("waypoint-manager-noop", (a, arg, ctx) -> true)
        .register("waypoint-create-open", (a, arg, ctx) -> {
          ctx.startWaypointDraft(null);
          return true;
        })
        .register("waypoint-shuffle-color", (a, arg, ctx) -> {
          ctx.uiState().put("waypointDraftColor", ctx.randomWaypointColor());
          return true;
        })
        .registerPrefix("waypoint-edit:", (a, id, ctx) -> {
          Waypoint point = ctx.findWaypoint(id);
          if (point != null) ctx.startWaypointDraft(point);
          return true;
        })
        .registerPrefix("waypoint-remove:", (a, id, ctx) -> {
          Settings settings = ctx.settings();
          if (settings.waypoints.find(id) != null) {
            ctx.actions().checkpoint();
            settings.waypoints.remove(id);
            ctx.markChanged();
            ctx.notifyMessage(ctx.tr("waypoint.removed"));
          }
          return true;
        })
        .registerPrefix("waypoint-visibility:", (a, id, ctx) -> {
          Waypoint point = ctx.findWaypoint(id);
          if (point != null) {
            ctx.actions().checkpoint();
            point.visible = !point.visible;
            ctx.markChanged();
          }
          return true;
        })
        .registerPrefix("waypoint-bind-world:", (a, id, ctx) -> {
          String currentWorld = Waypoint.normalizeWorld(ctx.actions().currentWorldId());
          Waypoint point = ctx.findWaypoint(id);
          if (point != null && !currentWorld.isEmpty()) {
            ctx.actions().checkpoint();
            point.world = currentWorld;
            point.worldLabel = Waypoint.normalizeWorldLabel(ctx.actions().currentWorldLabel());
            ctx.markChanged();
            ctx.notifyMessage(ctx.tr("waypoint.bound_world"));
          }
          return true;
        })
        .register("waypoint-delete-all", (a, arg, ctx) -> {
          Map<String, Object> ui = ctx.uiState();
          if (!Boolean.TRUE.equals(ui.get("waypointDeleteConfirm"))) {
            ui.put("waypointDeleteConfirm", true);
          } else {
            ctx.actions().checkpoint();
            String currentWorld = Waypoint.normalizeWorld(ctx.actions().currentWorldId());
            boolean showAll = "all".equals(String.valueOf(ui.get("waypointScope")));
            Settings settings = ctx.settings();
            if (settings.waypoints.points != null) {
              if (showAll || currentWorld.isEmpty()) {
                settings.waypoints.points.clear();
              } else {
                settings.waypoints.removeWorld(currentWorld);
              }
            }
            ui.put("waypointDeleteConfirm", false);
            ctx.markChanged();
            ctx.notifyMessage(ctx.tr("waypoint.deleted_all"));
          }
          return true;
        })
        .register("waypoint-delete-cancel", (a, arg, ctx) -> {
          ctx.uiState().put("waypointDeleteConfirm", false);
          return true;
        })
        .register("waypoint-apply", (a, arg, ctx) -> {
          ctx.applyWaypointDraft();
          return true;
        })
        .register("waypoint-cancel", (a, arg, ctx) -> {
          Map<String, Object> ui = ctx.uiState();
          if (ctx.isStandaloneWaypoint() || !ctx.isWaypointReturnList()) {
            ctx.closeWaypointManager();
          } else if ("waypoints".equals(ctx.page())) {
            ui.put("waypointManager", "");
            ui.put("waypointDraftId", "");
            ui.put("waypointDeleteConfirm", false);
          } else if ("edit".equals(ui.get("waypointManager"))
              || "create".equals(ui.get("waypointManager"))) {
            ui.put("waypointManager", "list");
          } else {
            ctx.closeWaypointManager();
          }
          return true;
        });
  }
}
