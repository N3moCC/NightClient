package dev.nightclient.platform.mixin;

import com.mojang.blaze3d.vertex.VertexSorting;
import dev.nightclient.config.OptimizationFlags;
import dev.nightclient.platform.BenchmarkDirector;
import dev.nightclient.platform.OptimizationBridge;
import dev.nightclient.renderer.StableQuadOrder;
@@QUAD_SORT_IMPORT@@
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(VertexSorting.class)
public interface OptStableQuadOrderMixin {
  @Inject(
      method = "byDistance(Lcom/mojang/blaze3d/vertex/VertexSorting$DistanceFunction;)Lcom/mojang/blaze3d/vertex/VertexSorting;",
      at = @At("RETURN"), cancellable = true)
  private static void nightclient$wrapDistanceSorter(
      VertexSorting.DistanceFunction distance, CallbackInfoReturnable<VertexSorting> callback) {
    VertexSorting vanilla = callback.getReturnValue();
    callback.setReturnValue(centers -> {
      if (OptimizationBridge.isOptActive(OptimizationFlags.OPT_171_STABLE_QUAD_ORDER)) {
        @@QUAD_SORT_SCRATCH@@
        int[] sorted = StableQuadOrder.trySort(@@QUAD_SORT_SIZE@@,
            index -> distance.apply(@@QUAD_SORT_CENTER@@));
        if (sorted != null) {
          BenchmarkDirector.recordQuadSort();
          return sorted;
        }
      }
      return vanilla.sort(centers);
    });
  }
}
