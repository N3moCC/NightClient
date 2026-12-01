  @@QUAD_TOPOLOGY_FIELD@@

  @Override
  public void putBakedQuad(PoseStack.Pose pose, BakedQuad quad, QuadInstance instance) {
    if (!OptimizationBridge.opt169ModernBakedQuad || OptimizationBridge.sodiumLoaded
        || !NC_LITTLE_ENDIAN || !@@QUAD_ENTITY_FORMAT@@ || !this.building
        || this.vertexSize != 36 || @@QUAD_TOPOLOGY_MISMATCH@@
        || this.vertices > 16777211) {
      VertexConsumer.super.putBakedQuad(pose, quad, instance);
      return;
    }

    Vector3f scratch = new Vector3f();
    pose.transformNormal(quad.direction().getUnitVec3f(), scratch);
    int packedNormal = ncPackNormal(scratch.x, scratch.y, scratch.z);
    int emission = quad.materialInfo().lightEmission();
    int overlay = instance.overlayCoords();
    Matrix4f transform = pose.pose();

    this.ensureBuilding();
    this.endLastVertex();
    long pointer = this.buffer.reserve(4 * 36);
    this.vertexPointer = pointer + 3 * 36;
    this.vertices += 4;
    this.elementsToFill = 0;

    for (int corner = 0; corner < 4; corner++, pointer += 36) {
      transform.transformPosition(quad.position(corner), scratch);
      long uv = quad.packedUV(corner);
      MemoryUtil.memPutFloat(pointer, scratch.x);
      MemoryUtil.memPutFloat(pointer + 4, scratch.y);
      MemoryUtil.memPutFloat(pointer + 8, scratch.z);
      MemoryUtil.memPutInt(pointer + 12, ARGB.toABGR(instance.getColor(corner)));
      MemoryUtil.memPutInt(pointer + 16, (int) (uv >>> 32));
      MemoryUtil.memPutInt(pointer + 20, (int) uv);
      MemoryUtil.memPutInt(pointer + 24, overlay);
      MemoryUtil.memPutInt(pointer + 28, instance.getLightCoordsWithEmission(corner, emission));
      MemoryUtil.memPutShort(pointer + 32, (short) packedNormal);
      MemoryUtil.memPutByte(pointer + 34, (byte) (packedNormal >>> 16));
    }
  }
