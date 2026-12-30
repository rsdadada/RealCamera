package com.xtracr.realcamera.util;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;

/** Mojang and JOML both store columns first. Convert only at the pose boundary. */
public final class MatrixBridge {
    private static final ThreadLocal<FloatBuffer> BUFFER = ThreadLocal.withInitial(() -> BufferUtils.createFloatBuffer(16));

    public static Matrix4f read(com.mojang.math.Matrix4f matrix) {
        FloatBuffer buffer = BUFFER.get().clear();
        matrix.store(buffer);
        return new Matrix4f(buffer);
    }

    public static Matrix3f read(com.mojang.math.Matrix3f matrix) {
        FloatBuffer buffer = BUFFER.get().clear();
        matrix.store(buffer);
        return new Matrix3f(buffer);
    }

    public static com.mojang.math.Matrix4f pose(Matrix4f matrix) {
        var result = new com.mojang.math.Matrix4f();
        result.load(matrix.get(BUFFER.get().clear()));
        return result;
    }

    public static void apply(PoseStack stack, Matrix4f matrix) {
        var model = pose(matrix);
        stack.mulPoseMatrix(model);
        stack.last().normal().mul(new com.mojang.math.Matrix3f(model));
    }

    public static Vector3f vector(Vec3 v) {
        return new Vector3f((float) v.x, (float) v.y, (float) v.z);
    }

    public static Vec3 position(Vector3f v) {
        return new Vec3(v.x(), v.y(), v.z());
    }
}
