package com.xtracr.realcamera.renderer.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.xtracr.realcamera.renderer.state.gui.GuiCulledModelsRenderState;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.jspecify.annotations.NonNull;

public final class GuiCulledModelsRenderer extends PictureInPictureRenderer<GuiCulledModelsRenderState> {
    public static final int MIN_Z = 0, MAX_Z = 200;

    public GuiCulledModelsRenderer() {
    }

    @Override
    public @NonNull Class<GuiCulledModelsRenderState> getRenderStateClass() {
        return GuiCulledModelsRenderState.class;
    }

    @Override
    protected void renderToTexture(@NonNull GuiCulledModelsRenderState renderState, @NonNull PoseStack poseStack, @NonNull SubmitNodeCollector submitNodeCollector) {
        poseStack.mulPose(renderState.transform());

        float minEntityZ = MIN_Z, maxEntityZ = MAX_Z;
        for (var record : renderState.snapshots()) {
            for (var vertex : record) {
                if (vertex.z() < minEntityZ) minEntityZ = vertex.z();
                if (vertex.z() > maxEntityZ) maxEntityZ = vertex.z();
            }
        }
        Matrix4f positionMatrix = poseStack.last().pose().scale(1, 1, MAX_Z / (maxEntityZ - minEntityZ)).translate(0, 0, -minEntityZ);
        Matrix3f normalMatrix = positionMatrix.normal(new Matrix3f());
        for (var record : renderState.snapshots()) {
            submitNodeCollector.submitCustomGeometry(poseStack, record.renderType(), (_, buffer) -> {
                if (!record.renderType().canConsolidateConsecutiveGeometry()) {
                    for (var vertex : record) vertex.render(buffer, positionMatrix, normalMatrix);
                    return;
                }
                for (var primitive : record.primitives()) {
                    for (var vertex : primitive) vertex.render(buffer, positionMatrix, normalMatrix);
                }
            });
        }
    }

    @Override
    protected float getTranslateY(final int height, final int guiScale) {
        return height / 2.0f;
    }

    @Override
    protected @NonNull String getTextureLabel() {
        return "realcamera.culled_models";
    }
}
