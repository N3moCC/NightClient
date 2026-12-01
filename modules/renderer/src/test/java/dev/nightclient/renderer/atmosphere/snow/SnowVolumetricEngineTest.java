package dev.nightclient.renderer.atmosphere.snow;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import dev.nightclient.renderer.atmosphere.AtmosphereEngine;
import dev.nightclient.renderer.atmosphere.AtmosphereWorldAccess;
import dev.nightclient.renderer.model.CosmeticModelMesh;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

final class SnowVolumetricEngineTest {

  @Test
  void blockClassifierDistinguishesTerrainBuildingsPlantArchetypesCropsHeatAndExclusions() {
    assertEquals(
        SnowBlockCategory.SOLID_TERRAIN,
        SnowBlockCategory.classifyPath("grass_block", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.SOLID_TERRAIN,
        SnowBlockCategory.classifyPath("dirt_path", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.SOLID_BUILDING,
        SnowBlockCategory.classifyPath("oak_planks", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.SOLID_BUILDING,
        SnowBlockCategory.classifyPath("oak_log", false, true, false, false, false));
    assertEquals(
        SnowBlockCategory.STAIRS,
        SnowBlockCategory.classifyPath("spruce_stairs", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.SLAB,
        SnowBlockCategory.classifyPath("cobblestone_slab", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.SLAB,
        SnowBlockCategory.classifyPath("chest", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.FENCE_OR_WALL,
        SnowBlockCategory.classifyPath("oak_fence", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.FENCE_OR_WALL,
        SnowBlockCategory.classifyPath("stone_brick_wall", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.LEAVES,
        SnowBlockCategory.classifyPath("spruce_leaves", true, false, false, false, false));
    assertEquals(
        SnowBlockCategory.LEAVES,
        SnowBlockCategory.classifyPath("flowering_azalea", false, false, false, false, false));

    assertEquals(
        SnowBlockCategory.PLANT_LOW_GRASS,
        SnowBlockCategory.classifyPath("short_grass", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.PLANT_LOW_GRASS,
        SnowBlockCategory.classifyPath("fern", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.PLANT_TALL_BUSH,
        SnowBlockCategory.classifyPath("sweet_berry_bush", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.PLANT_TALL_BUSH,
        SnowBlockCategory.classifyPath("large_fern", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.PLANT_FLOWER,
        SnowBlockCategory.classifyPath("poppy", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.CROP_PLANT,
        SnowBlockCategory.classifyPath("wheat", false, false, false, false, false));

    assertTrue(SnowBlockCategory.letsSnowPassThrough(SnowBlockCategory.PLANT_LOW_GRASS));
    assertTrue(SnowBlockCategory.letsSnowPassThrough(SnowBlockCategory.PLANT_TALL_BUSH));
    assertTrue(SnowBlockCategory.letsSnowPassThrough(SnowBlockCategory.PLANT_FLOWER));
    assertTrue(SnowBlockCategory.letsSnowPassThrough(SnowBlockCategory.CROP_PLANT));
    assertTrue(SnowBlockCategory.hasAdaptivePlantSnow(SnowBlockCategory.PLANT_LOW_GRASS));
    assertTrue(SnowBlockCategory.hasAdaptivePlantSnow(SnowBlockCategory.PLANT_TALL_BUSH));
    assertFalse(SnowBlockCategory.hasAdaptivePlantSnow(SnowBlockCategory.PLANT_FLOWER));

    assertEquals(
        SnowBlockCategory.VANILLA_SNOW,
        SnowBlockCategory.classifyPath("snow", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.LILY_PAD,
        SnowBlockCategory.classifyPath("lily_pad", false, false, false, false, false));

    for (String hot : new String[] {"torch", "soul_lantern", "campfire", "magma_block", "glowstone", "lava"}) {
      assertEquals(
          SnowBlockCategory.HEAT_SOURCE,
          SnowBlockCategory.classifyPath(hot, false, false, false, false, false),
          hot);
    }

    for (String excluded :
        new String[] {
          "rail",
          "powered_rail",
          "redstone_wire",
          "oak_door",
          "oak_sign",
          "white_carpet",
          "stone_button",
          "oak_pressure_plate",
          "ladder",
          "vine",
          "sugar_cane",
          "bamboo",
          "cactus",
          "iron_bars",
          "glass_pane",
          "white_bed"
        }) {
      assertEquals(
          SnowBlockCategory.NONE,
          SnowBlockCategory.classifyPath(excluded, false, false, false, false, false),
          excluded);
    }

    assertEquals(
        SnowBlockCategory.TRANSPARENT_SMOOTH,
        SnowBlockCategory.classifyPath("glass", false, false, false, false, false));
    assertEquals(
        SnowBlockCategory.TRANSPARENT_SMOOTH,
        SnowBlockCategory.classifyPath("blue_ice", false, false, false, false, false));
  }

  @Test
  void mesherGeneratesAirtightSolidVolumePlantTuftsSpruceCapsAndLodReduction() {
    SnowWorldAccess.ChunkScratch scratch = new SnowWorldAccess.ChunkScratch();
    scratch.reset(0, 0);

    for (int pz = 0; pz < SnowWorldAccess.PADDED_SIDE; pz++) {
      for (int px = 0; px < SnowWorldAccess.PADDED_SIDE; px++) {
        if (px == 3 && pz == 3) {
          scratch.addSurface(px, pz, 64, SnowBlockCategory.SOLID_TERRAIN, 4, 0, SnowBlockCategory.NONE, 1.0f, SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP);
          continue;
        }
        if (px == 6 && pz == 6) {
          scratch.addSurface(px, pz, 64, SnowBlockCategory.SOLID_TERRAIN, 15, 15, SnowBlockCategory.NONE, 1.0f,
              (byte) (SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP | SnowWorldAccess.ChunkScratch.FLAG_ADJACENT_HEAT));
          continue;
        }
        if (px == 9 && pz == 9) {
          scratch.columnTopSolidY[SnowWorldAccess.ChunkScratch.colIndex(px, pz)] = 67;
          scratch.addSurface(px, pz, 67, SnowBlockCategory.SOLID_BUILDING, 15, 0, SnowBlockCategory.NONE, 1.0f, SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP);
          continue;
        }
        if (px == 11 && pz == 4) {
          int slot = scratch.addSurface(px, pz, 64, SnowBlockCategory.STAIRS, 15, 0, SnowBlockCategory.NONE, 1.0f, (byte) 0);
          scratch.addShapeBox(slot, 0.0f, 0.0f, 1.0f, 1.0f, 0.5f);
          scratch.addShapeBox(slot, 0.0f, 0.0f, 0.5f, 1.0f, 1.0f);
          continue;
        }
        if (px == 12 && pz == 4) {
          int slot = scratch.addSurface(px, pz, 64, SnowBlockCategory.FENCE_OR_WALL, 15, 0, SnowBlockCategory.NONE, 1.0f, (byte) 0);
          scratch.addShapeBox(slot, 0.375f, 0.375f, 0.625f, 0.625f, 1.0f);
          continue;
        }
        if (px == 13 && pz == 13) {
          scratch.addSurface(px, pz, 70, SnowBlockCategory.LEAVES, 10, 0, SnowBlockCategory.NONE, 1.0f, (byte) 0);
          scratch.addSurface(px, pz, 64, SnowBlockCategory.SOLID_TERRAIN, 13, 0, SnowBlockCategory.PLANT_TALL_BUSH, 1.0f,
              (byte) (SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP
                  | SnowWorldAccess.ChunkScratch.FLAG_UNDER_CANOPY
                  | SnowWorldAccess.ChunkScratch.FLAG_TALL_PLANT_DOUBLE));
          continue;
        }
        if (px == 5 && pz == 10) {
          scratch.addSurface(px, pz, 64, SnowBlockCategory.SOLID_TERRAIN, 15, 0, SnowBlockCategory.NONE, 0.9375f,
              (byte) (SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP | SnowWorldAccess.ChunkScratch.FLAG_THIN_PROFILE));
          continue;
        }
        if (px == 4 && pz == 12) {
          scratch.addSurface(px, pz, 64, SnowBlockCategory.SOLID_TERRAIN, 15, 0, SnowBlockCategory.CROP_PLANT, 0.9375f,
              (byte) (SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP | SnowWorldAccess.ChunkScratch.FLAG_THIN_PROFILE));
          continue;
        }
        if (px == 7 && pz == 12) {
          scratch.addSurface(px, pz, 64, SnowBlockCategory.SOLID_TERRAIN, 15, 0, SnowBlockCategory.PLANT_LOW_GRASS, 1.0f,
              SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP);
          continue;
        }
        if (px == 2 && pz == 14) {
          scratch.addSurface(px, pz, 63, SnowBlockCategory.LILY_PAD, 15, 0, SnowBlockCategory.NONE, 0.016f, (byte) 0);
          continue;
        }

        scratch.columnTopSolidY[SnowWorldAccess.ChunkScratch.colIndex(px, pz)] = 64;
        scratch.addSurface(px, pz, 64, SnowBlockCategory.SOLID_TERRAIN, 15, 0, SnowBlockCategory.NONE, 1.0f, SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP);
      }
    }

    SnowChunkMesher mesher = new SnowChunkMesher();
    SnowChunkMesher.BuildParams params = new SnowChunkMesher.BuildParams();

    SnowChunkMesher.MeshOutput nearOut = mesher.build(scratch, SnowChunkMesher.LOD_NEAR, params);
    assertTrue(nearOut.vertexCount > 2500);
    assertTrue(nearOut.indexCount > 4000);
    assertEquals(0, nearOut.indexCount % 3);
    assertEquals(nearOut.vertexCount * SnowChunkMesher.VERTEX_STRIDE, nearOut.vertexBytes.remaining());
    assertEquals(nearOut.indexCount * 4, nearOut.indexBytes.remaining());
    assertTrue(nearOut.minY >= 62.5f && nearOut.maxY <= 72.5f);

    ByteBuffer ib = nearOut.indexBytes.duplicate().order(ByteOrder.nativeOrder());
    for (int i = 0; i < nearOut.indexCount; i++) {
      int idx = ib.getInt();
      assertTrue(idx >= 0 && idx < nearOut.vertexCount, "Out-of-range index: " + idx);
    }
    ByteBuffer vb = nearOut.vertexBytes.duplicate().order(ByteOrder.nativeOrder());
    int plantTuftVerts = 0;
    int leafVerts = 0;
    for (int v = 0; v < nearOut.vertexCount; v++) {
      short kind = vb.getShort(v * SnowChunkMesher.VERTEX_STRIDE + 24);
      if (kind == SnowChunkMesher.KIND_PLANT) plantTuftVerts++;
      if (kind == SnowChunkMesher.KIND_LEAVES) leafVerts++;
    }
    assertTrue(plantTuftVerts > 0, "Expected adaptive 3D snow tufts on grass/tall bush");
    assertTrue(leafVerts > 0, "Expected shaded lower spruce leaf (skyLight=10) to receive 3D snow cap");

    int nearTris = nearOut.indexCount / 3;
    SnowChunkMesher.MeshOutput midOut = mesher.build(scratch, SnowChunkMesher.LOD_MID, params);
    int midTris = midOut.indexCount / 3;
    assertTrue(midTris > 100);
    assertTrue(midTris < nearTris / 4, "LOD_MID should have >4x fewer triangles than 4x4 LOD_NEAR");

    params.groundCover = 0.0f;
    SnowChunkMesher.MeshOutput emptyOut = mesher.build(scratch, SnowChunkMesher.LOD_NEAR, params);
    assertEquals(0, emptyOut.vertexCount);
    assertEquals(0, emptyOut.indexCount);
  }

  @Test
  void adjacentChunksSharePositionsAndLightingAcrossLods() {
    SnowChunkMesher mesher = new SnowChunkMesher();
    SnowChunkMesher.BuildParams params = new SnowChunkMesher.BuildParams();
    SnowWorldAccess.ChunkScratch scratch = new SnowWorldAccess.ChunkScratch();
    fillBorder(scratch, -1);
    SnowChunkMesher.MeshOutput near = mesher.build(scratch, SnowChunkMesher.LOD_NEAR, params);
    List<String> nearGround = borderVertices(near, 16.0f, SnowChunkMesher.KIND_TERRAIN);
    List<String> nearLeaves = borderVertices(near, 16.0f, SnowChunkMesher.KIND_LEAVES);
    fillBorder(scratch, 0);
    SnowChunkMesher.MeshOutput mid = mesher.build(scratch, SnowChunkMesher.LOD_MID, params);
    assertFalse(nearGround.isEmpty());
    assertFalse(nearLeaves.isEmpty());
    assertEquals(nearGround, borderVertices(mid, 0.0f, SnowChunkMesher.KIND_TERRAIN));
    assertEquals(nearLeaves, borderVertices(mid, 0.0f, SnowChunkMesher.KIND_LEAVES));
  }

  private static void fillBorder(SnowWorldAccess.ChunkScratch scratch, int chunkX) {
    scratch.reset(chunkX, 0);
    int halo = SnowWorldAccess.HALO;
    for (int z = 0; z < SnowWorldAccess.PADDED_SIDE; z++) {
      for (int x = 0; x < SnowWorldAccess.PADDED_SIDE; x++) {
        int wx = (chunkX << 4) + x - halo;
        int wz = z - halo;
        boolean windbreak = wx == -3 && wz == 7;
        int y = windbreak ? 66 : 64;
        scratch.columnTopSolidY[SnowWorldAccess.ChunkScratch.colIndex(x, z)] = (short) y;
        scratch.addSurface(x, z, y, SnowBlockCategory.SOLID_TERRAIN, 15, wz == 7 ? 9 : 0,
            SnowBlockCategory.NONE, wx < 0 ? 1.0f : 0.9375f,
            wx < 0 ? 0 : SnowWorldAccess.ChunkScratch.FLAG_THIN_PROFILE);
        if (Math.abs(wx) < 3 && wz >= 4 && wz <= 11) {
          scratch.addSurface(x, z, 70, SnowBlockCategory.LEAVES, wx < 0 ? 15 : 12, 0,
              SnowBlockCategory.NONE, 1.0f, (byte) 0);
        }
      }
    }
  }

  private static List<String> borderVertices(SnowChunkMesher.MeshOutput mesh, float x, int kind) {
    ByteBuffer vertices = mesh.vertexBytes.duplicate().order(ByteOrder.nativeOrder());
    List<String> edge = new ArrayList<>();
    for (int i = 0; i < mesh.vertexCount; i++) {
      int base = i * SnowChunkMesher.VERTEX_STRIDE;
      float z = vertices.getFloat(base + 8);
      if (vertices.getFloat(base) != x || z < 6.0f || z > 9.0f
          || vertices.getShort(base + 24) != kind) continue;
      assertEquals(Math.round(z), z, "Both resolutions must use identical border topology");
      edge.add(z + "/" + vertices.getFloat(base + 4) + "/" + vertices.getInt(base + 12)
          + "/" + vertices.getFloat(base + 16) + "/" + vertices.getFloat(base + 20)
          + "/" + vertices.getShort(base + 26) + "/" + vertices.getShort(base + 28)
          + "/" + vertices.getInt(base + 32));
    }
    return edge.stream().distinct().sorted().toList();
  }

  @Test
  void continuousMidDistanceSnowReusesVerticesAcrossBlocks() {
    SnowWorldAccess.ChunkScratch scratch = new SnowWorldAccess.ChunkScratch();
    scratch.reset(0, 0);
    for (int z = 0; z < SnowWorldAccess.PADDED_SIDE; z++) {
      for (int x = 0; x < SnowWorldAccess.PADDED_SIDE; x++) {
        scratch.addSurface(x, z, 64, SnowBlockCategory.SOLID_TERRAIN, 15, 0,
            SnowBlockCategory.NONE, 1, (byte) 0);
      }
    }
    SnowChunkMesher.MeshOutput mesh =
        new SnowChunkMesher().build(scratch, SnowChunkMesher.LOD_MID, new SnowChunkMesher.BuildParams());
    assertEquals(17 * 17, mesh.vertexCount);
    assertEquals(16 * 16 * 6, mesh.indexCount);
  }

  @Test
  void chunkBuildBudgetCountsMissingChunksAndBorderEditsDirtyNeighbors() {
    SnowChunkManager manager = new SnowChunkManager();
    int[] scanCalls = {0};
    SnowWorldAccess world = new SnowWorldAccess() {
      @Override public boolean scanSnowChunk(int x, int z, int cameraY, ChunkScratch scratch) {
        scanCalls[0]++;
        return false;
      }
      @Override public void collectSnowEntities(
          double x, double y, double z, float radius, EntityConsumer consumer) {}
    };
    Object worldId = new Object();
    ByteBuffer ubo = ByteBuffer.allocate(SnowChunkManager.CHUNK_UBO_TOTAL_BYTES);
    manager.updateAndPrepareDraws(worldId, world, 4, 65, 4, null, 1, .5f, .5f, .1f, .8f, .8f, .8f, ubo);
    assertTrue(scanCalls[0] >= 1 && scanCalls[0] <= 3);
    for (int i = 0; i < SnowChunkManager.SLOT_COUNT; i++) manager.slot(i).dirty = false;
    manager.markBlockDirty(14, 14);
    for (int i = 0; i < SnowChunkManager.SLOT_COUNT; i++) {
      SnowChunkManager.ChunkSlot slot = manager.slot(i);
      boolean expected = slot.chunkX >= 0 && slot.chunkX <= 1 && slot.chunkZ >= 0 && slot.chunkZ <= 1;
      assertEquals(expected, slot.dirty);
    }
  }

  @Test
  void changingMeshResolutionReusesWorldSamplesUntilTheChunkChanges() {
    SnowChunkManager manager = new SnowChunkManager();
    int[] centerScans = {0};
    SnowWorldAccess world = new SnowWorldAccess() {
      @Override public boolean scanSnowChunk(int x, int z, int cameraY, ChunkScratch scratch) {
        if (x == 0 && z == 0) centerScans[0]++;
        return true;
      }
      @Override public void collectSnowEntities(
          double x, double y, double z, float radius, EntityConsumer consumer) {}
    };
    Object id = new Object();
    ByteBuffer ubo = ByteBuffer.allocate(SnowChunkManager.CHUNK_UBO_TOTAL_BYTES);
    for (int frame = 0; frame < 36; frame++) {
      manager.updateAndPrepareDraws(id, world, 4, 65, 4, null, 1, .5f, .5f, .1f, .8f, .8f, .8f, ubo);
    }
    assertEquals(SnowChunkMesher.LOD_NEAR, manager.slot(0).lod);
    for (int frame = 0; frame < 36; frame++) {
      manager.updateAndPrepareDraws(id, world, 36, 65, 4, null, 1, .5f, .5f, .1f, .8f, .8f, .8f, ubo);
    }
    assertEquals(SnowChunkMesher.LOD_MID, manager.slot(0).lod);
    assertEquals(1, centerScans[0]);
    manager.markChunkDirty(0, 0);
    for (int frame = 0; frame < 10; frame++) {
      manager.updateAndPrepareDraws(id, world, 36, 65, 4, null, 1, .5f, .5f, .1f, .8f, .8f, .8f, ubo);
    }
    assertEquals(2, centerScans[0]);
  }

  @Test
  void mesherSkipsIndoorBlocksAndMeltsAroundWarmth() {
    SnowWorldAccess.ChunkScratch indoor = new SnowWorldAccess.ChunkScratch();
    indoor.reset(0, 0);
    indoor.addSurface(5, 5, 64, SnowBlockCategory.SOLID_TERRAIN, 6, 0, SnowBlockCategory.NONE, 1.0f, SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP);

    SnowChunkMesher mesher = new SnowChunkMesher();
    SnowChunkMesher.BuildParams params = new SnowChunkMesher.BuildParams();
    assertEquals(0, mesher.build(indoor, SnowChunkMesher.LOD_NEAR, params).vertexCount);

    SnowWorldAccess.ChunkScratch hot = new SnowWorldAccess.ChunkScratch();
    hot.reset(0, 0);
    hot.addSurface(5, 5, 64, SnowBlockCategory.SOLID_TERRAIN, 15, 15, SnowBlockCategory.NONE, 1.0f,
        (byte) (SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP | SnowWorldAccess.ChunkScratch.FLAG_ADJACENT_HEAT));
    params.warmMelt = 1.0f;
    assertEquals(0, mesher.build(hot, SnowChunkMesher.LOD_NEAR, params).vertexCount);

    params.warmMelt = 0.0f;
    assertTrue(mesher.build(hot, SnowChunkMesher.LOD_NEAR, params).vertexCount > 0);
  }

  @Test
  void trampleField512StampsSmoothBootPrintsRefillsAndIsolatesElevationBands() {
    assertEquals(512, SnowTrampleField.TEX_SIZE);
    assertEquals(16, SnowTrampleField.TEXELS_PER_BLOCK);

    SnowTrampleField trample = new SnowTrampleField();
    trample.beginFrame(10.0, 65.6, 10.0, 0.016f, 1.0f);

    trample.recordEntityStep(1, 10.0, 64.0, 10.0, 0.6f, 0.0f, true, false, SnowWorldAccess.ENTITY_HUMANOID_ARMOR, 1.0f);
    trample.recordEntityStep(1, 10.0, 64.0, 10.65, 0.6f, 0.0f, true, false, SnowWorldAccess.ENTITY_HUMANOID_ARMOR, 1.0f);
    assertTrue(trample.consumeDirty());
    assertTrue(trample.hasMarks());

    float maxDepth = 0.0f;
    float maxBerm = 0.0f;
    for (double dz = 10.2; dz <= 11.1; dz += 0.0625) {
      for (double dx = 9.5; dx <= 10.5; dx += 0.0625) {
        maxDepth = Math.max(maxDepth, trample.sampleDepthWorld(dx, dz));
        maxBerm = Math.max(maxBerm, trample.sampleBermWorld(dx, dz));
      }
    }
    assertTrue(maxDepth > 0.45f, "Walking should indent snow depth cleanly: " + maxDepth);
    assertTrue(maxBerm > 0.12f, "Walking should push up a smooth snow berm: " + maxBerm);

    int encodedBridge = SnowTrampleField.encodeBandY(80.0f, trample.referenceBaseY());
    assertEquals(80.0f, SnowTrampleField.decodeBandY(encodedBridge, trample.referenceBaseY()), 0.51f);

    for (int f = 0; f < 4500; f++) {
      trample.beginFrame(10.0, 65.6, 10.0, 0.05f, 1.5f);
    }
    float afterRefill = trample.sampleDepthWorld(10.125, 10.65);
    assertEquals(0.0f, afterRefill, 1.0e-4f, "Snowfall should eventually refill old footprints");
    assertFalse(trample.hasMarks(), "An empty field should not be sampled by the snow shader");
  }

  @Test
  void bootStampsUseSubBlockPrecisionFarFromOrigin() {
    SnowTrampleField trample = new SnowTrampleField();
    double farX = 29_999_998.25;
    double farZ = -29_999_996.5;
    trample.beginFrame(farX, 65.6, farZ, 0.016f, 1.0f);
    trample.stampBootPrint(farX, 64.5, farZ, 0, 1, 0.22f, 0.12f, 1.0f);
    assertTrue(trample.sampleDepthWorld(farX, farZ) > 0.8f);
    assertEquals(0.0f, trample.sampleDepthWorld(farX + 0.5, farZ));
    int band = SnowTrampleField.encodeBandY(64.5f, trample.referenceBaseY());
    assertEquals(64.5f, SnowTrampleField.decodeBandY(band, trample.referenceBaseY()));
  }

  @Test
  void footprintsUploadOnlyChangedRegionsAcrossTheToroidalSeam() {
    SnowTrampleField trample = new SnowTrampleField();
    trample.beginFrame(0, 65.6, 0, 0.016f, 1.0f);
    assertTrue(trample.needsFullUpload());
    trample.consumeDirty();
    trample.beginFrame(-0.125, 65.6, -0.125, 0.016f, 1.0f);
    assertFalse(trample.hasDirtyTexels(), "Moving over empty texels should not upload the field");
    trample.recordEntityStep(1, 0, 64, -0.6, 0.6f, 0, true, false,
        SnowWorldAccess.ENTITY_HUMANOID_ARMOR, 1.0f);
    trample.recordEntityStep(1, 0, 64, 0.05, 0.6f, 0, true, false,
        SnowWorldAccess.ENTITY_HUMANOID_ARMOR, 1.0f);
    assertTrue(trample.hasDirtyTexels());
    assertFalse(trample.needsFullUpload());
    int area = 0;
    int regions = 0;
    for (int tile = 0; tile < SnowTrampleField.UPLOAD_TILES; tile++) {
      int width = trample.uploadWidth(tile);
      int height = trample.uploadHeight(tile);
      if (width <= 0 || height <= 0) continue;
      regions++;
      area += width * height;
      ByteBuffer rgba = ByteBuffer.allocate(width * height * 4);
      trample.writeRgbaBytes(rgba, trample.uploadX(tile), trample.uploadY(tile), width, height);
      assertEquals(width * height * 4, rgba.remaining());
    }
    assertTrue(regions > 1, "A stamp crossing the seam should update both sides");
    assertTrue(area < 1024, "A single print should update only a small part of the 512x512 field");
  }

  @Test
  void humanoidSnowMeshBuilderGeneratesValidClosedHeadAndShoulderBones() {
    CosmeticModelMesh bare = SnowEntityMeshBuilder.humanoidMesh(false, false);
    CosmeticModelMesh armored = SnowEntityMeshBuilder.humanoidMesh(true, true);
    assertNotNull(bare);
    assertNotNull(armored);
    assertSame(bare, SnowEntityMeshBuilder.humanoidMesh(false, false), "Mesh variants should be cached");
    assertTrue(bare.hasBone(CosmeticModelMesh.BONE_HEAD));
    assertTrue(bare.hasBone(CosmeticModelMesh.BONE_LEFT_ARM));
    assertTrue(bare.hasBone(CosmeticModelMesh.BONE_RIGHT_ARM));
    assertTrue(bare.vertexCount > 100);
    assertTrue(bare.triangleCount > 100);
    assertEquals(64, bare.textureWidth);
    assertEquals(64, bare.textureHeight);
    assertTrue(armored.maxY > bare.maxY, "Helmet variant should sit higher than bare head cap");
    for (int idx : bare.indices) {
      assertTrue(idx >= 0 && idx < bare.vertexCount);
    }
  }

  @Test
  void entityTrackerBuildsReal3DMobSnowMeshAndSkipsHumanoidsAndExcludedMobs() {
    assertEquals(SnowWorldAccess.ENTITY_QUADRUPED, SnowEntityTracker.classifyEntitySnow("cow", true, false));
    assertEquals(SnowWorldAccess.ENTITY_BIPED, SnowEntityTracker.classifyEntitySnow("villager", true, false));
    assertEquals(SnowWorldAccess.ENTITY_HUMANOID_ARMOR, SnowEntityTracker.classifyEntitySnow("player", true, true));
    assertEquals(SnowWorldAccess.ENTITY_HUMANOID_ARMOR, SnowEntityTracker.classifyEntitySnow("zombie", true, false));
    assertEquals(SnowWorldAccess.ENTITY_HUMANOID_ARMOR, SnowEntityTracker.classifyEntitySnow("skeleton", true, false));
    assertEquals(SnowWorldAccess.ENTITY_VEHICLE, SnowEntityTracker.classifyEntitySnow("oak_boat", false, false));
    assertEquals(SnowWorldAccess.ENTITY_EQUINE, SnowEntityTracker.classifyEntitySnow("skeleton_horse", true, false));
    assertEquals(SnowWorldAccess.ENTITY_MINECART, SnowEntityTracker.classifyEntitySnow("chest_minecart", false, false));
    assertEquals(-1, SnowEntityTracker.classifyEntitySnow("blaze", true, false));
    assertEquals(-1, SnowEntityTracker.classifyEntitySnow("magma_cube", true, false));
    assertEquals(-1, SnowEntityTracker.classifyEntitySnow("enderman", true, false));
    assertEquals(-1, SnowEntityTracker.classifyEntitySnow("item", false, false));
    assertEquals(-1, SnowEntityTracker.classifyEntitySnow("arrow", false, false));
    assertEquals(-1, SnowEntityTracker.classifyEntitySnow("text_display", false, false));

    SnowEntityTracker tracker = new SnowEntityTracker();
    SnowEntityMesh entityMesh = new SnowEntityMesh();

    tracker.beginFrame();
    tracker.observeEntity(10, 5, 64, 5, 0.9f, 1.4f, 45, false, false, true,
        SnowWorldAccess.ENTITY_QUADRUPED, 15, 0, 0, 65.6, 0, 0.05f, 1, 0.1f, 0.8f);
    assertEquals(0, tracker.buildEntitySnowMesh(entityMesh, 0.8f, null),
        "Freshly encountered mobs start without snow");
    for (int i = 0; i < 32; i++) {
      tracker.beginFrame();
      tracker.observeEntity(10, 5, 64, 5, 0.9f, 1.4f, 45, false, false, true,
          SnowWorldAccess.ENTITY_QUADRUPED, 15, 0, 0, 65.6, 0, 0.05f, 1, 0.1f, 0.8f);
      tracker.observeEntity(11, 4, 64, 4, 0.6f, 1.8f, 0, false, true, true,
          SnowWorldAccess.ENTITY_HUMANOID_ARMOR, 15, 0, 0, 65.6, 0, 0.05f, 1, 0.1f, 0.8f);
    }
    assertTrue(tracker.humanoidLoad(11) > 0.3f, "Humanoids accumulate their own snow for the model pass");
    int built = tracker.buildEntitySnowMesh(entityMesh, 0.8f, null);
    assertEquals(1, built, "Only non-humanoid mob should enter dynamic SnowEntityMesh");
    assertTrue(entityMesh.hasGeometry());
    assertEquals(0, entityMesh.indexCount() % 3);
    assertEquals(entityMesh.vertexCount() * SnowChunkMesher.VERTEX_STRIDE, entityMesh.vertexBytes().remaining());

    for (int f = 0; f < 120; f++) {
      tracker.beginFrame();
      tracker.observeEntity(10, 5.0, 64.0, 5.0, 0.9f, 1.4f, 45.0f, false, false, true,
          SnowWorldAccess.ENTITY_QUADRUPED, 0, 12, 0.0, 65.6, 0.0, 0.05f, 1.0f, 0.1f, 0.8f);
    }
    assertEquals(0, tracker.buildEntitySnowMesh(entityMesh, 0.8f, null));
    assertFalse(entityMesh.hasGeometry());
  }

  @Test
  void humanoidDustStartsEmptyAndClearsInWaterOrAfterSnowfallStops() {
    SnowEntityTracker tracker = new SnowEntityTracker();
    for (int i = 0; i < 10; i++) observePlayer(tracker, false, true, 1.0f);
    assertTrue(tracker.humanoidLoad(7) > 0.25f);
    for (int i = 0; i < 15; i++) observePlayer(tracker, false, true, 0.0f);
    assertEquals(0.0f, tracker.humanoidLoad(7));
    for (int i = 0; i < 10; i++) observePlayer(tracker, false, true, 1.0f);
    observePlayer(tracker, true, true, 1.0f);
    assertEquals(0.0f, tracker.humanoidLoad(7));
    observePlayer(tracker, false, false, 1.0f);
    assertEquals(0.0f, tracker.humanoidLoad(7));
  }

  private static void observePlayer(
      SnowEntityTracker tracker, boolean wet, boolean enabled, float snowfall) {
    tracker.beginFrame();
    tracker.observeEntity(7, 0, 64, 0, 0.6f, 1.8f, 0, wet, true, enabled,
        SnowWorldAccess.ENTITY_HUMANOID_ARMOR, 15, 0, 0, 65, 0, 0.10f, snowfall, 0.15f, 0.8f);
  }

  @Test
  void heightSliderControlsActualThicknessFromBareTerrainToDeepSnow() {
    SnowWorldAccess.ChunkScratch scratch = new SnowWorldAccess.ChunkScratch();
    scratch.reset(0, 0);
    for (int z = 0; z < SnowWorldAccess.PADDED_SIDE; z++) {
      for (int x = 0; x < SnowWorldAccess.PADDED_SIDE; x++) {
        scratch.addSurface(x, z, 63, SnowBlockCategory.SOLID_TERRAIN, 15, 0,
            SnowBlockCategory.NONE, 1, (byte) 0);
      }
    }
    SnowChunkMesher mesher = new SnowChunkMesher();
    SnowChunkMesher.BuildParams settings = new SnowChunkMesher.BuildParams();
    settings.thickness = 0;
    assertEquals(0, mesher.build(scratch, SnowChunkMesher.LOD_NEAR, settings).vertexCount);
    settings.thickness = 0.1f;
    float dust = mesher.build(scratch, SnowChunkMesher.LOD_NEAR, settings).maxY - 64;
    settings.thickness = 1.0f;
    float drift = mesher.build(scratch, SnowChunkMesher.LOD_NEAR, settings).maxY - 64;
    assertTrue(dust > 0.0f && dust < 0.12f);
    assertTrue(drift > 0.55f);
    assertTrue(drift > 5.0f * dust);
  }

  @Test
  void denseCrowdsFillTheEntityBudgetWithCompleteMeshes() {
    SnowEntityTracker tracker = new SnowEntityTracker();
    SnowEntityMesh mesh = new SnowEntityMesh();
    for (int frame = 0; frame < 20; frame++) {
      tracker.beginFrame();
      for (int i = 0; i < 180; i++) {
        tracker.observeEntity(i, 40.0 - i * 0.21, 64, 0, 1.4f, 2.7f, 0.0f,
            false, false, true, SnowWorldAccess.ENTITY_BIPED, 15, 0, 0, 65, 0,
            0.016f, 1, 0.1f, 0.8f);
      }
    }
    assertEquals(SnowEntityTracker.MAX_MESH_ENTITIES, tracker.buildEntitySnowMesh(mesh, 1.0f, null));
    int pillows = 3 * SnowEntityTracker.MAX_MESH_ENTITIES;
    assertEquals(pillows * 26, mesh.vertexCount());
    assertEquals(pillows * 144, mesh.indexCount());
    float furthest = 0.0f;
    ByteBuffer data = mesh.vertexBytes().duplicate().order(ByteOrder.nativeOrder());
    for (int i = 0; i < mesh.vertexCount(); i++) {
      furthest = Math.max(furthest, data.getFloat(i * SnowChunkMesher.VERTEX_STRIDE));
    }
    assertTrue(furthest < 17.0f, "Late nearby mobs should displace earlier and more distant entries");
  }

  @Test
  void atmosphereEngineRunsFullV2VolumetricSnowPipelineEndToEnd() {
    class MockSnowWorld implements AtmosphereWorldAccess, SnowWorldAccess {
      final Object id = new Object();

      @Override public Object worldIdentity() { return id; }
      @Override public boolean isOverworld() { return true; }
      @Override public long dayTime() { return 6000L; }
      @Override public int renderDistanceChunks() { return 12; }
      @Override public boolean cameraSubmerged() { return false; }
      @Override public int skyLightAt(int x, int y, int z) { return 15; }
      @Override public boolean scanColumn(int x, int camFootY, int z, int[] out) {
        out[0] = 65; out[1] = 65; out[2] = 1; out[3] = 0; out[4] = BROAD_GROUND_COVER;
        if (out.length > 5) out[5] = x == 8 && z == 8 ? 2 : 0;
        return true;
      }

      @Override
      public boolean scanSnowChunk(int chunkX, int chunkZ, int camFootY, ChunkScratch scratch) {
        for (int pz = 0; pz < PADDED_SIDE; pz++) {
          for (int px = 0; px < PADDED_SIDE; px++) {
            scratch.columnTopSolidY[ChunkScratch.colIndex(px, pz)] = 64;
            scratch.addSurface(px, pz, 64, SnowBlockCategory.SOLID_TERRAIN, 15, 0,
                SnowBlockCategory.NONE, 1.0f, ChunkScratch.FLAG_FULL_TOP);
          }
        }
        return true;
      }

      @Override
      public void collectSnowEntities(double camX, double camY, double camZ, float maxRadius, EntityConsumer consumer) {
        consumer.accept(42, camX + 2.0, 65.0, camZ - 4.0, 0.9f, 1.4f, 30.0f,
            true, false, false, true, ENTITY_QUADRUPED, 15, 0);
      }
    }

    Settings s = new Settings();
    s.atmosphere.enabled = true;
    s.atmosphere.mode = "snow";
    AtmosphereEngine engine = new AtmosphereEngine();
    MockSnowWorld world = new MockSnowWorld();

    float[] idMat = {1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1};
    float[] proj = {1.2f,0,0,0, 0,1.8f,0,0, 0,0,-1.002f,-1f, 0,0,-0.2002f,0};

    AtmosphereEngine.FramePlan plan = engine.prepareFrame(
        s, world, 1920, 1080, 8.0, 66.6, 8.0, 0f, 0f, idMat, proj, 0);
    assertTrue(plan.active);
    assertTrue(plan.drawAtmosphere);
    assertTrue(plan.drawSnowMesh, "Volumetric 3D snow mesh pass should be active");
    assertTrue(plan.snowVisibleChunkCount > 0);
    assertEquals(AtmosphereEngine.SNOW_FRAME_UBO_BYTES, plan.snowFrameUbo.remaining());
    assertFalse(plan.drawSnowEntities, "Entity snow starts clear on entering the world");
    assertTrue(plan.drawPrecip);
    int plantTexel = engine.columns().argbTexels()[32 * 128 + 32 * 2 + 1];
    assertEquals(2, (plantTexel >>> 19) & 3, "Only the column containing a plant receives its height");
    assertEquals(0.40f, plan.moodUbo.getFloat(352), 1.0e-5f, "Default cornerFrost=true should pass frost strength");
    assertEquals(0.40f, plan.precipUbo.getFloat(164), 1.0e-5f, "Default cornerFrost=true should pass frost to precip");

    s.atmosphere.snowCover.cornerFrost = false;
    AtmosphereEngine.FramePlan noFrostPlan = engine.prepareFrame(
        s, world, 1920, 1080, 8.0, 66.6, 8.0, 0f, 0f, idMat, proj, 0);
    assertEquals(0.0f, noFrostPlan.moodUbo.getFloat(352), 1.0e-6f, "cornerFrost=false must zero moodDetail[0]");
    assertEquals(0.0f, noFrostPlan.precipUbo.getFloat(164), 1.0e-6f, "cornerFrost=false must zero fallDetail[5]");

    s.atmosphere.snowCover.thickness = 0;
    AtmosphereEngine.FramePlan noCover = engine.prepareFrame(
        s, world, 1920, 1080, 8.0, 66.6, 8.0, 0f, 0f, idMat, proj, 0);
    assertEquals(0, noCover.snowVisibleChunkCount);
    assertTrue(noCover.drawPrecip, "Changing the cover height does not stop snowfall");

    engine.onSnowBlockDirty(16, 8);
    engine.onSnowChunkDirty(0, 0);
  }
}
