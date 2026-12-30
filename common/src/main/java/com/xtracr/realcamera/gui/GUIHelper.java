package com.xtracr.realcamera.gui;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xtracr.realcamera.renderer.state.VertexData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.xtracr.realcamera.gui.LegacyLayout.ScreenRectangle;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import com.xtracr.realcamera.renderer.state.Primitive;
import com.xtracr.realcamera.renderer.state.ModelSnapshot;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

public final class GUIHelper {
    public static final int MODEL_MIN_Z = 0, MODEL_MAX_Z = 200;

    public static void enableScissor(PoseStack graphics, ScreenRectangle rectangle) {
        var window = Minecraft.getInstance().getWindow();
        double scale = window.getGuiScale();
        RenderSystem.enableScissor((int) (rectangle.left() * scale), (int) (window.getHeight() - rectangle.bottom() * scale),
                (int) (rectangle.width() * scale), (int) (rectangle.height() * scale));
    }

    public static void fill(PoseStack graphics, float x0, float y0, float x1, float y1, int argb) {
        fill(graphics, x0, y0, x1, y1, 0, argb);
    }

    public static void fill(PoseStack graphics, float x0, float y0, float x1, float y1, float z, int argb) {
        var matrix4f = graphics.last().pose();
        if (x0 < x1) {
            float o = x0;
            x0 = x1;
            x1 = o;
        }
        if (y0 < y1) {
            float o = y0;
            y0 = y1;
            y1 = o;
        }
        VertexConsumer buffer = beginQuad();
        buffer.vertex(matrix4f, x0, y0, z).color(argb).endVertex();
        buffer.vertex(matrix4f, x0, y1, z).color(argb).endVertex();
        buffer.vertex(matrix4f, x1, y1, z).color(argb).endVertex();
        buffer.vertex(matrix4f, x1, y0, z).color(argb).endVertex();
        endQuad();
    }

    private static VertexConsumer beginQuad() {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableTexture();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        var builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        return builder;
    }

    private static void endQuad() {
        Tesselator.getInstance().end();
        RenderSystem.enableTexture();
        RenderSystem.disableBlend();
    }

    public static void outline(PoseStack graphics, float x, float y, float width, float height, int argb) {
        fill(graphics, x, y, x + width, y + 1, argb);
        fill(graphics, x, y + height - 1, x + width, y + height, argb);
        fill(graphics, x, y + 1, x + 1, y + height - 1, argb);
        fill(graphics, x + width - 1, y + 1, x + width, y + height - 1, argb);
    }

    public static void triangleOrQuad(PoseStack graphics, Primitive primitive, float z, int argb) {
        triangleOrQuad(graphics, primitive, z, argb, false);
    }

    public static void triangleOrQuad(PoseStack graphics, Primitive primitive, float z, int argb, boolean reverse) {
        int count = primitive.vertexCount();
        if (count < 3) return;
        VertexConsumer buffer = beginQuad();
        for (int i = 0; i < 4; i++) {
            int index = Math.min(count - 1, i);
            var vertex = primitive.vertex(reverse ? count - 1 - index : index);
            buffer.vertex(vertex.x(), vertex.y(), z).color(argb).endVertex();
        }
        endQuad();
    }

    public static void vector(PoseStack graphics, Vec3 start, Vec3 vector, float z, int argb) {
        VertexConsumer buffer = Minecraft.getInstance().renderBuffers().bufferSource().getBuffer(RenderType.lines());
        buffer.vertex((float) start.x, (float) start.y, z).color(argb).normal((float) vector.x, (float) vector.y, 0).endVertex();
        buffer.vertex((float) (start.x + vector.x), (float) (start.y + vector.y), z).color(argb).normal((float) vector.x, (float) vector.y, 0).endVertex();
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
    }

    public static void culledModels(PoseStack graphics, List<ModelSnapshot> modelRecords, Matrix4f transform) {
        float minEntityZ = MODEL_MIN_Z, maxEntityZ = MODEL_MAX_Z;
        for (ModelSnapshot record : modelRecords) {
            for (VertexData vertex : record) {
                if (vertex.z() < minEntityZ) minEntityZ = vertex.z();
                if (vertex.z() > maxEntityZ) maxEntityZ = vertex.z();
            }
        }
        Matrix4f positionMatrix = new Matrix4f(transform).scale(1, 1, MODEL_MAX_Z / (maxEntityZ - minEntityZ)).translate(0, 0, -minEntityZ);
        Matrix3f normalMatrix = positionMatrix.normal(new Matrix3f());
        modelRecords.forEach(record -> {
            VertexConsumer buffer = Minecraft.getInstance().renderBuffers().bufferSource().getBuffer(record.renderType());
            if (!record.renderType().canConsolidateConsecutiveGeometry()) {
                for (VertexData vertex : record) vertex.render(buffer, positionMatrix, normalMatrix);
                return;
            }
            for (var primitive : record.primitives()) {
                for (VertexData vertex : primitive) vertex.render(buffer, positionMatrix, normalMatrix);
            }
        });
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
    }

    public static void flattenedModels(PoseStack graphics, List<ModelSnapshot> textureRecords, Matrix4f positionMatrix) {
        textureRecords.forEach(record -> {
            VertexConsumer buffer = Minecraft.getInstance().renderBuffers().bufferSource().getBuffer(record.renderType());
            Vector3f position = new Vector3f();
            for (VertexData vertex : record) {
                position.set(vertex.u(), vertex.v(), 0).mulPosition(positionMatrix);
                buffer.vertex(position.x(), position.y(), 0).color(vertex.argb()).uv(vertex.u(), vertex.v())
                        .overlayCoords(vertex.overlay()).uv2(vertex.light()).normal(0, 0, 1).endVertex();
            }
        });
        Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
    }
}
