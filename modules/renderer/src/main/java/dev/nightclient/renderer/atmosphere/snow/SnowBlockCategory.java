package dev.nightclient.renderer.atmosphere.snow;

public final class SnowBlockCategory {
  private SnowBlockCategory() {}

  public static final byte NONE = 0;

  public static final byte PLANT_LOW_GRASS = 1;

  public static final byte PLANT_TALL_BUSH = 2;

  public static final byte PLANT_FLOWER = 3;

  public static final byte CROP_PLANT = 4;

  public static final byte SOLID_TERRAIN = 5;

  public static final byte SOLID_BUILDING = 6;

  public static final byte SLAB = 7;

  public static final byte STAIRS = 8;

  public static final byte FENCE_OR_WALL = 9;

  public static final byte LEAVES = 10;

  public static final byte VANILLA_SNOW = 11;

  public static final byte LILY_PAD = 12;

  public static final byte HEAT_SOURCE = 13;

  public static final byte WATER = 14;

  public static final byte TRANSPARENT_SMOOTH = 15;

  public static final byte PASS_THROUGH_PLANT = PLANT_LOW_GRASS;

  public static boolean letsSnowPassThrough(int category) {
    return category == PLANT_LOW_GRASS
        || category == PLANT_TALL_BUSH
        || category == PLANT_FLOWER
        || category == CROP_PLANT;
  }

  public static boolean hasAdaptivePlantSnow(int category) {
    return category == PLANT_LOW_GRASS || category == PLANT_TALL_BUSH;
  }

  public static boolean canHoldSnow(int category) {
    return category == SOLID_TERRAIN
        || category == SOLID_BUILDING
        || category == SLAB
        || category == STAIRS
        || category == FENCE_OR_WALL
        || category == LEAVES
        || category == VANILLA_SNOW
        || category == LILY_PAD;
  }

  public static boolean isWindbreak(int category) {
    return category == SOLID_TERRAIN
        || category == SOLID_BUILDING
        || category == STAIRS
        || category == FENCE_OR_WALL
        || category == TRANSPARENT_SMOOTH;
  }

  public static boolean needsShapeInspection(int category) {
    return category == SLAB
        || category == STAIRS
        || category == FENCE_OR_WALL
        || category == VANILLA_SNOW
        || category == SOLID_TERRAIN;
  }

  public static byte classifyPath(
      String path,
      boolean isLeavesTag,
      boolean isLogsTag,
      boolean isFlowersOrSaplingsTag,
      boolean isWaterFluid,
      boolean isLavaFluid) {
    if (isLavaFluid) return HEAT_SOURCE;
    if (isWaterFluid) return WATER;
    if (path == null || path.isEmpty()) return NONE;
    if (isLeavesTag) return LEAVES;

    if (path.equals("air")
        || path.equals("cave_air")
        || path.equals("void_air")
        || path.equals("barrier")
        || path.equals("light")
        || path.equals("structure_void")
        || path.equals("moving_piston")
        || path.equals("piston_head")) {
      return NONE;
    }

    if (path.equals("fire")
        || path.equals("soul_fire")
        || path.equals("lava")
        || path.equals("magma_block")
        || path.equals("glowstone")
        || path.equals("sea_lantern")
        || path.equals("shroomlight")
        || path.equals("jack_o_lantern")
        || path.equals("beacon")
        || path.equals("end_rod")
        || path.equals("conduit")
        || path.equals("respawn_anchor")
        || path.contains("campfire")
        || path.contains("torch")
        || path.contains("lantern")
        || path.contains("froglight")
        || path.contains("candle")) {
      return HEAT_SOURCE;
    }

    if (path.equals("water") || path.equals("bubble_column")) return WATER;
    if (path.equals("lily_pad")) return LILY_PAD;
    if (path.contains("kelp")
        || path.contains("seagrass")
        || path.contains("coral")
        || path.equals("sea_pickle")
        || path.equals("frogspawn")) {
      return NONE;
    }

    if (path.equals("snow")) return VANILLA_SNOW;
    if (path.equals("snow_block") || path.equals("powder_snow")) return SOLID_TERRAIN;

    if (path.contains("glass_pane") || path.equals("iron_bars") || path.equals("chain")) {
      return NONE;
    }
    if (path.contains("glass")
        || path.equals("ice")
        || path.equals("packed_ice")
        || path.equals("blue_ice")
        || path.equals("frosted_ice")
        || path.equals("slime_block")
        || path.equals("honey_block")) {
      return TRANSPARENT_SMOOTH;
    }

    if (path.contains("leaves")
        || path.equals("azalea")
        || path.equals("flowering_azalea")
        || path.equals("nether_wart_block")
        || path.equals("warped_wart_block")) {
      return LEAVES;
    }

    if (path.equals("tall_grass")
        || path.equals("tall_dry_grass")
        || path.equals("large_fern")
        || path.equals("sweet_berry_bush")
        || path.equals("sunflower")
        || path.equals("lilac")
        || path.equals("rose_bush")
        || path.equals("peony")
        || path.equals("pitcher_plant")
        || path.equals("big_dripleaf")
        || path.equals("big_dripleaf_stem")) {
      return PLANT_TALL_BUSH;
    }

    if (path.equals("grass")
        || path.equals("short_grass")
        || path.equals("short_dry_grass")
        || path.equals("fern")
        || path.equals("dead_bush")
        || path.equals("bush")
        || path.equals("firefly_bush")
        || path.equals("crimson_roots")
        || path.equals("warped_roots")
        || path.equals("nether_sprouts")
        || path.equals("hanging_roots")
        || path.equals("small_dripleaf")
        || path.equals("bamboo_sapling")
        || path.contains("sapling")) {
      return PLANT_LOW_GRASS;
    }

    if (isFlowersOrSaplingsTag
        || path.equals("leaf_litter")
        || path.equals("wildflowers")
        || path.equals("pink_petals")
        || path.equals("dandelion")
        || path.equals("poppy")
        || path.equals("blue_orchid")
        || path.equals("allium")
        || path.equals("azure_bluet")
        || path.equals("oxeye_daisy")
        || path.equals("cornflower")
        || path.equals("lily_of_the_valley")
        || path.equals("wither_rose")
        || path.equals("torchflower")
        || path.equals("eyeblossom")
        || path.equals("open_eyeblossom")
        || path.equals("closed_eyeblossom")
        || path.equals("cactus_flower")
        || path.equals("brown_mushroom")
        || path.equals("red_mushroom")
        || path.equals("crimson_fungus")
        || path.equals("warped_fungus")
        || path.equals("spore_blossom")
        || path.contains("tulip")
        || path.contains("flower")) {
      return PLANT_FLOWER;
    }

    if (path.equals("wheat")
        || path.equals("carrots")
        || path.equals("potatoes")
        || path.equals("beetroots")
        || path.equals("nether_wart")
        || path.equals("melon_stem")
        || path.equals("attached_melon_stem")
        || path.equals("pumpkin_stem")
        || path.equals("attached_pumpkin_stem")
        || path.equals("torchflower_crop")
        || path.equals("pitcher_crop")
        || path.equals("cocoa")) {
      return CROP_PLANT;
    }

    if (path.contains("rail")
        || path.contains("button")
        || path.contains("pressure_plate")
        || path.contains("carpet")
        || (path.contains("door") && !path.contains("trapdoor"))
        || path.contains("sign")
        || path.contains("banner")
        || path.contains("bed")
        || path.contains("head")
        || path.contains("skull")
        || path.contains("potted_")
        || path.contains("portal")
        || path.contains("amethyst_bud")
        || path.equals("amethyst_cluster")
        || path.equals("redstone_wire")
        || path.equals("repeater")
        || path.equals("comparator")
        || path.equals("lever")
        || path.equals("tripwire")
        || path.equals("tripwire_hook")
        || path.equals("string")
        || path.equals("cobweb")
        || path.equals("ladder")
        || path.equals("vine")
        || path.equals("weeping_vines")
        || path.equals("weeping_vines_plant")
        || path.equals("twisting_vines")
        || path.equals("twisting_vines_plant")
        || path.equals("cave_vines")
        || path.equals("cave_vines_plant")
        || path.equals("glow_lichen")
        || path.equals("sculk_vein")
        || path.equals("pale_hanging_moss")
        || path.equals("scaffolding")
        || path.equals("sugar_cane")
        || path.equals("bamboo")
        || path.equals("cactus")
        || path.equals("chorus_plant")
        || path.equals("chorus_flower")
        || path.equals("pointed_dripstone")
        || path.equals("lightning_rod")
        || path.equals("bell")
        || path.equals("flower_pot")
        || path.equals("cake")
        || path.equals("brewing_stand")
        || path.equals("enchanting_table")
        || path.equals("ender_chest")
        || path.equals("dragon_egg")
        || path.equals("turtle_egg")
        || path.equals("sniffer_egg")
        || path.equals("anvil")
        || path.equals("chipped_anvil")
        || path.equals("damaged_anvil")
        || path.equals("grindstone")
        || path.equals("stonecutter")
        || path.equals("lectern")
        || path.equals("cauldron")
        || path.contains("_cauldron")
        || path.equals("hopper")
        || path.equals("spawner")
        || path.equals("trial_spawner")
        || path.equals("vault")
        || path.equals("sculk_sensor")
        || path.equals("calibrated_sculk_sensor")
        || path.equals("sculk_shrieker")
        || path.equals("decorated_pot")
        || path.equals("heavy_core")) {
      return NONE;
    }

    if (path.contains("stairs")) return STAIRS;
    if (path.contains("slab")
        || path.contains("trapdoor")
        || path.equals("daylight_detector")
        || path.equals("chest")
        || path.equals("trapped_chest")
        || path.equals("composter")
        || path.contains("shulker_box")) {
      return SLAB;
    }
    if (path.contains("fence") || path.endsWith("_wall")) {
      return FENCE_OR_WALL;
    }

    if (isLogsTag
        || path.endsWith("_log")
        || path.endsWith("_wood")
        || path.endsWith("_stem")
        || path.endsWith("_hyphae")
        || path.contains("planks")
        || path.contains("brick")
        || path.contains("cobble")
        || path.contains("concrete")
        || path.contains("terracotta")
        || path.contains("wool")
        || path.contains("quartz")
        || path.contains("polished_")
        || path.contains("cut_")
        || path.contains("chiseled_")
        || path.contains("smooth_")
        || path.contains("tiles")
        || path.contains("copper")
        || path.contains("iron_block")
        || path.contains("gold_block")
        || path.contains("diamond_block")
        || path.contains("emerald_block")
        || path.contains("netherite_block")
        || path.contains("purpur")
        || path.contains("prismarine")
        || path.contains("bookshelf")
        || path.contains("barrel")
        || path.contains("hay_block")
        || path.equals("crafting_table")
        || path.equals("cartography_table")
        || path.equals("fletching_table")
        || path.equals("smithing_table")
        || path.equals("loom")
        || path.equals("furnace")
        || path.equals("blast_furnace")
        || path.equals("smoker")
        || path.equals("dispenser")
        || path.equals("dropper")
        || path.equals("observer")
        || path.equals("piston")
        || path.equals("sticky_piston")
        || path.equals("jukebox")
        || path.equals("note_block")
        || path.equals("beehive")
        || path.equals("bee_nest")
        || path.equals("pumpkin")
        || path.equals("carved_pumpkin")
        || path.equals("melon")
        || path.equals("tnt")
        || path.equals("sponge")
        || path.equals("wet_sponge")
        || path.equals("dried_kelp_block")
        || path.equals("target")
        || path.equals("lodestone")) {
      return SOLID_BUILDING;
    }

    return SOLID_TERRAIN;
  }
}
