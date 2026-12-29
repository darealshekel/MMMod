package com.mmm.mixin;

import com.mmm.feature.BlockEspRenderer;
import com.mmm.feature.BreakingIndicatorRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class WorldRendererMixin
{
    @Inject(method = "submitBlockDestroyAnimation", at = @At("HEAD"), cancellable = true)
    private void mmm$suppressVanillaBreakingOverlay(PoseStack matrices,
                                                    SubmitNodeCollector submitNodeCollector,
                                                    LevelRenderState worldRenderState,
                                                    CallbackInfo ci)
    {
        if (BreakingIndicatorRenderer.replacesVanillaOverlay(worldRenderState))
        {
            ci.cancel();
        }
    }

    @Inject(method = "submitBlockOutline", at = @At("HEAD"), cancellable = true)
    private void mmm$renderCustomBlockEspOutline(PoseStack matrices,
                                                 SubmitNodeCollector submitNodeCollector,
                                                 LevelRenderState worldRenderState,
                                                 CallbackInfo ci)
    {
        BlockEspRenderer.Target target = BlockEspRenderer.getTarget(worldRenderState);
        if (target == null)
        {
            return;
        }

        ci.cancel();
        BlockOutlineRenderState outlineRenderState = worldRenderState.blockOutlineRenderState;
        if (!target.withinBorder() || outlineRenderState == null)
        {
            return;
        }

        BlockPos pos = target.pos();
        Vec3 cameraPos = worldRenderState.cameraRenderState != null && worldRenderState.cameraRenderState.pos != null
                ? worldRenderState.cameraRenderState.pos
                : Vec3.ZERO;
        matrices.pushPose();
        try
        {
            matrices.translate(pos.getX() - cameraPos.x, pos.getY() - cameraPos.y, pos.getZ() - cameraPos.z);
            submitNodeCollector.submitShapeOutline(matrices, outlineRenderState.shape(), RenderTypes.lines(),
                    target.outlineColor(), 1.0F, outlineRenderState.isTranslucent());
        }
        finally
        {
            matrices.popPose();
        }
    }
}
