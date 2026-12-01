package dev.nightclient.platform.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nightclient.platform.LegacyModelPoseStack;
import java.util.Deque;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(PoseStack.class)
public abstract class OptLegacyModelPoseStackMixin implements LegacyModelPoseStack {
  @Shadow @Final private Deque<PoseStack.Pose> poseStack;
  @Shadow public abstract void pushPose();

  @Unique private PoseStack.Pose nightclient$spareModelPose;

  @Override
  public void nightclient$pushModelPose() {
    PoseStack.Pose recycled = nightclient$spareModelPose;
    if (recycled == null) {
      pushPose();
      return;
    }

    nightclient$spareModelPose = null;
    PoseStack.Pose parent = poseStack.getLast();
    recycled.pose().set(parent.pose());
    recycled.normal().set(parent.normal());
    @@MODEL_POSE_COPY_NORMAL_FLAG@@
    poseStack.addLast(recycled);
  }

  @Override
  public void nightclient$popModelPose() {
    nightclient$spareModelPose = poseStack.removeLast();
  }
}
