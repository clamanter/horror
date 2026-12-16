package com.horrormod.client;

import com.horrormod.entity.StalkerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Рисует PNG как плоскую картинку, всегда повёрнутую лицом к игроку. */
public class StalkerRenderer extends EntityRenderer<StalkerEntity> {
    private static final int FULL_BRIGHT = 15728880;

    public StalkerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(StalkerEntity e) {
        return Textures.entity(e.getVariant());
    }

    @Override
    public void render(StalkerEntity e, float yaw, float partialTick, PoseStack ps,
                       MultiBufferSource buffers, int light) {
        int v = e.getVariant();
        float h = Textures.WORLD_HEIGHT[v];
        float w = h * Textures.W[v] / (float) Textures.H[v];
        float hw = w / 2F;

        ps.pushPose();
        ps.mulPose(this.entityRenderDispatcher.cameraOrientation());
        ps.mulPose(Axis.YP.rotationDegrees(180.0F));

        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(e)));
        PoseStack.Pose pose = ps.last();
        Matrix4f m = pose.pose();
        Matrix3f n = pose.normal();
        vertex(vc, m, n, -hw, 0, 0F, 1F);
        vertex(vc, m, n, hw, 0, 1F, 1F);
        vertex(vc, m, n, hw, h, 1F, 0F);
        vertex(vc, m, n, -hw, h, 0F, 0F);
        ps.popPose();
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float u, float v) {
        vc.vertex(m, x, y, 0.0F).color(255, 255, 255, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL_BRIGHT)
                .normal(n, 0.0F, 1.0F, 0.0F).endVertex();
    }
}
