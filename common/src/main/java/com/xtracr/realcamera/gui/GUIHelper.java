package com.xtracr.realcamera.gui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xtracr.realcamera.mixin.accessor.GuiGraphicsAccessor;
import com.xtracr.realcamera.renderer.state.ModelSnapshot;
import com.xtracr.realcamera.renderer.state.VertexData;
import com.xtracr.realcamera.renderer.state.Primitive;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

public class GUIHelper {
    public static final int MODEL_MIN_Z = 0, MODEL_MAX_Z = 200;

    public static void enableScissor(GuiGraphics graphics, ScreenRectangle rectangle) {
        graphics.enableScissor(rectangle.left(), rectangle.top(), rectangle.right(), rectangle.bottom());
    }

    public static void fill(GuiGraphics graphics, float x0, float y0, float x1, float y1, int argb) {
        fill(graphics, x0, y0, x1, y1, 0, argb);
    }

    public static void fill(GuiGraphics graphics, float x0, float y0, float x1, float y1, float z, int argb) {
        Matrix4f matrix4f = graphics.pose().last().pose();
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
        VertexConsumer buffer = ((GuiGraphicsAccessor) graphics).realcamera$getBufferSource().getBuffer(RenderType.gui());
        buffer.addVertex(matrix4f, x0, y0, z).setColor(argb);
        buffer.addVertex(matrix4f, x0, y1, z).setColor(argb);
        buffer.addVertex(matrix4f, x1, y1, z).setColor(argb);
        buffer.addVertex(matrix4f, x1, y0, z).setColor(argb);
        graphics.flush();
    }

    public static void outline(GuiGraphics graphics, float x, float y, float width, float height, int argb) {
        fill(graphics, x, y, x + width, y + 1, argb);
        fill(graphics, x, y + height - 1, x + width, y + height, argb);
        fill(graphics, x, y + 1, x + 1, y + height - 1, argb);
        fill(graphics, x + width - 1, y + 1, x + width, y + height - 1, argb);
    }

    public static void triangleOrQuad(GuiGraphics graphics, Primitive primitive, float z, int argb) {
        triangleOrQuad(graphics, primitive, z, argb, false);
    }

    public static void triangleOrQuad(GuiGraphics graphics, Primitive primitive, float z, int argb, boolean reverse) {
        int count = primitive.vertexCount();
        if (count < 3) return;
        VertexConsumer buffer = ((GuiGraphicsAccessor) graphics).realcamera$getBufferSource().getBuffer(RenderType.gui());
        for (int i = 0; i < 4; i++) {
            int index = Math.min(count - 1, i);
            var vertex = primitive.vertex(reverse ? count - 1 - index : index);
            buffer.addVertex(vertex.x(), vertex.y(), z).setColor(argb);
        }
        graphics.flush();
    }

    public static void vector(GuiGraphics graphics, Vec3 start, Vec3 vector, float z, int argb) {
        VertexConsumer buffer = ((GuiGraphicsAccessor) graphics).realcamera$getBufferSource().getBuffer(RenderType.lines());
        buffer.addVertex((float) start.x, (float) start.y, z).setColor(argb).setNormal((float) vector.x, (float) vector.y, 0);
        buffer.addVertex((float) (start.x + vector.x), (float) (start.y + vector.y), z).setColor(argb).setNormal((float) vector.x, (float) vector.y, 0);
        graphics.flush();
    }

    public static void culledModels(GuiGraphics graphics, List<ModelSnapshot> modelRecords, Matrix4f transform) {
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
            VertexConsumer buffer = ((GuiGraphicsAccessor) graphics).realcamera$getBufferSource().getBuffer(record.renderType());
            if (!record.renderType().canConsolidateConsecutiveGeometry()) {
                for (VertexData vertex : record) vertex.render(buffer, positionMatrix, normalMatrix);
                return;
            }
            for (var primitive : record.primitives()) {
                for (VertexData vertex : primitive) vertex.render(buffer, positionMatrix, normalMatrix);
            }
        });
        graphics.flush();
    }

    public static void flattenedModels(GuiGraphics graphics, List<ModelSnapshot> textureRecords, Matrix4f positionMatrix) {
        textureRecords.forEach(record -> {
            VertexConsumer buffer = ((GuiGraphicsAccessor) graphics).realcamera$getBufferSource().getBuffer(record.renderType());
            Vector3f position = new Vector3f();
            for (VertexData vertex : record) {
                position.set(vertex.u(), vertex.v(), 0).mulPosition(positionMatrix);
                buffer.addVertex(position.x(), position.y(), 0, vertex.argb(), vertex.u(), vertex.v(), vertex.overlay(), vertex.light(), 0, 0, 1);
            }
        });
        graphics.flush();
    }
}
