package dev.nightclient.ui;

import dev.nightclient.config.Settings;

public final class ClassicHudFixtures {
  private ClassicHudFixtures() {}

  public static Settings resetClassicHud(Settings s) {
    s.hud.layoutOrder = 0;
    s.hud.scale = 1;
    s.hud.anchorX = 1;
    s.hud.anchorY = 0;
    s.hud.offsetX = -20;
    s.hud.offsetY = 90;
    s.hud.width = 148;

    s.inventory.layoutOrder = 0;
    s.inventory.scale = 1;
    s.inventory.anchorX = 1;
    s.inventory.anchorY = 1;
    s.inventory.offsetX = -20;
    s.inventory.offsetY = -54;
    s.inventory.width = 198;
    s.inventory.height = 80;

    s.tnt.layoutOrder = 0;
    s.tnt.scale = 1;
    s.tnt.anchorX = 0;
    s.tnt.anchorY = 0;
    s.tnt.offsetX = 20;
    s.tnt.offsetY = 90;
    s.tnt.width = 168;
    s.tnt.height = 96;

    s.armor.layoutOrder = 0;
    s.armor.scale = 1;
    s.armor.anchorX = 0;
    s.armor.anchorY = 1;
    s.armor.offsetX = 20;
    s.armor.offsetY = -56;
    s.armor.width = 128;
    s.armor.height = 50;
    s.armor.style = "visual";
    s.armor.durabilityPosition = "below";

    s.potions.layoutOrder = 0;
    s.potions.scale = 1;
    s.potions.anchorX = 0;
    s.potions.anchorY = 0;
    s.potions.offsetX = 20;
    s.potions.offsetY = 196;
    s.potions.width = 148;
    s.potions.height = 160;

    s.target.layoutOrder = 0;
    s.target.scale = 1;
    s.target.anchorX = .5f;
    s.target.anchorY = .5f;
    s.target.offsetX = 0;
    s.target.offsetY = 64;
    s.target.width = 115;
    s.target.height = 36;

    s.scoreboard.layoutOrder = 0;
    s.scoreboard.scale = 1;
    s.scoreboard.anchorX = 1;
    s.scoreboard.anchorY = .5f;
    s.scoreboard.offsetX = -10;
    s.scoreboard.offsetY = 0;

    s.keystrokes.layoutOrder = 0;
    s.keystrokes.scale = 1;
    s.keystrokes.anchorX = 0;
    s.keystrokes.anchorY = 0;
    s.keystrokes.offsetX = 20;
    s.keystrokes.offsetY = 20;

    s.coordinates.layoutOrder = 0;
    s.coordinates.scale = 1;
    s.coordinates.anchorX = 0;
    s.coordinates.anchorY = 1;
    s.coordinates.offsetX = 10;
    s.coordinates.offsetY = -10;

    s.ping.layoutOrder = 0;
    s.ping.scale = 1;
    s.ping.anchorX = 1;
    s.ping.anchorY = 0;
    s.ping.offsetX = -10;
    s.ping.offsetY = 10;

    s.fps.layoutOrder = 0;
    s.fps.scale = 1;
    s.fps.anchorX = 0;
    s.fps.anchorY = 0;
    s.fps.offsetX = 12;
    s.fps.offsetY = 38;

    s.minimap.layoutOrder = 0;
    s.minimap.scale = 1;
    s.minimap.anchorX = 0;
    s.minimap.anchorY = 0;
    s.minimap.offsetX = 10;
    s.minimap.offsetY = 10;

    return s;
  }
}
