package dev.nightclient.platform.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.nightclient.config.OptimizationFlags;
import dev.nightclient.platform.LegacyModelPoseStack;
import dev.nightclient.platform.OptimizationBridge;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ModelPart.class, priority = 900)
public abstract class OptLegacyModelPartPoseMixin {
  @Redirect(
      method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II@@MODEL_POSE_COLOR_DESC@@)V",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V"),
      require = 0)
  private void nightclient$pushPartPose(PoseStack stack, PoseStack pose, VertexConsumer consumer,
      int light, int overlay, @@MODEL_POSE_COLOR_PARAMS@@) {
    if (nightclient$canRecyclePose(consumer)) {
      ((LegacyModelPoseStack) (Object) stack).nightclient$pushModelPose();
    } else {
      stack.pushPose();
    }
  }

  @Redirect(
      method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II@@MODEL_POSE_COLOR_DESC@@)V",
      at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"),
      require = 0)
  private void nightclient$popPartPose(PoseStack stack, PoseStack pose, VertexConsumer consumer,
      int light, int overlay, @@MODEL_POSE_COLOR_PARAMS@@) {
    if (nightclient$canRecyclePose(consumer)) {
      ((LegacyModelPoseStack) (Object) stack).nightclient$popModelPose();
    } else {
      stack.popPose();
    }
  }

  @Unique
  private static boolean nightclient$canRecyclePose(VertexConsumer consumer) {
    return OptimizationBridge.isOptActive(OptimizationFlags.OPT_168_LEGACY_MODEL_POSE_REUSE)
        && consumer.getClass() == BufferBuilder.class;
  }
}
