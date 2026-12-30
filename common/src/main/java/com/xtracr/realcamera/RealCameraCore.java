package com.xtracr.realcamera;

import com.mojang.blaze3d.vertex.PoseStack;
import com.xtracr.realcamera.api.BindingContext;
import com.xtracr.realcamera.api.BindingResult;
import com.xtracr.realcamera.api.RealCameraAPI;
import com.xtracr.realcamera.compat.DisableHelper;
import com.xtracr.realcamera.compat.EMFCompat;
import com.xtracr.realcamera.config.BindTarget;
import com.xtracr.realcamera.config.ConfigFile;
import com.xtracr.realcamera.config.binding.OffsetConfig;
import com.xtracr.realcamera.config.binding.RenderConfig;
import com.xtracr.realcamera.renderer.MultiVertexCatcher;
import com.xtracr.realcamera.util.LocUtil;
import com.xtracr.realcamera.util.LookupContext;
import com.xtracr.realcamera.util.MathUtil;
import com.xtracr.realcamera.util.ReferenceFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.jetbrains.annotations.Nullable;

public final class RealCameraCore {
    private static final MultiVertexCatcher vertexCatcher = MultiVertexCatcher.create();
    private static ReferenceFrame smoothedCameraState = ReferenceFrame.IDENTITY;
    private static ReferenceFrame lastCameraState = ReferenceFrame.IDENTITY;
    @Nullable
    private static ResourceLocation currentTarget = null;
    private static boolean active = false, rendering = false;
    private static int failureFrames = 0;
    private static Vec3 cameraPos = Vec3.ZERO;

    public static boolean isActive() {
        return active;
    }

    public static boolean isRendering() {
        return isActive() && rendering;
    }

    public static @Nullable ResourceLocation currentTarget() {
        return currentTarget;
    }

    public static @Nullable OffsetConfig currentOffsets() {
        if (currentTarget == null) return null;
        BindTarget target = ConfigFile.bindTargets().find(currentTarget);
        return target == null ? null : target.offsets();
    }

    public static void initialize(Minecraft client) {
        Entity entity = client.getCameraEntity();
        active = ConfigFile.config().enabled && client.options.getCameraType().isFirstPerson() && entity != null && !DisableHelper.MAIN_FEATURE.disabled(entity);
        rendering = ConfigFile.config().renderModel && !DisableHelper.RENDER_MODEL.disabled(entity);
    }

    public static void register() {
        // Ordinary UV capture is the fallback after external and YSM approaches.
        RealCameraAPI.register(RealCamera.MOD_ID, Integer.MIN_VALUE, RealCameraCore::computeResult);
    }

    public static void reset() {
        active = false;
        lastCameraState = ReferenceFrame.IDENTITY;
        smoothedCameraState = ReferenceFrame.IDENTITY;
        currentTarget = null;
        failureFrames = 0;
        vertexCatcher.clear();
    }

    public static Vec3 getRawPos(Vec3 cameraPos, Vec3 entityPos) {
        OffsetConfig offsets = currentOffsets();
        if (offsets == null) return cameraPos;
        Vec3 rawPos = smoothedCameraState.origin().add(entityPos);
        return new Vec3(offsets.bindX ? rawPos.x() : cameraPos.x(), offsets.bindY ? rawPos.y() : cameraPos.y(), offsets.bindZ ? rawPos.z() : cameraPos.z());
    }

    /** @deprecated Use {@link #getEulerAngle(float, float, float)} when reading multiple angles. */
    @Deprecated
    public static float getPitch(float pitch) {
        return (float) getEulerAngle(pitch, 0, 0).x;
    }

    /** @deprecated Use {@link #getEulerAngle(float, float, float)} when reading multiple angles. */
    @Deprecated
    public static float getYaw(float yaw) {
        return (float) getEulerAngle(0, yaw, 0).y;
    }

    public static float getRoll(float lastRoll) {
        if (ConfigFile.config().isClassic) return lastRoll + ConfigFile.config().getClassicRoll();
        return (float) getEulerAngle(0, 0, lastRoll).z();
    }

    public static Vec3 getEulerAngle(float pitch, float yaw, float roll) {
        OffsetConfig offsets = currentOffsets();
        if (offsets == null || !offsets.bindRotation) return new Vec3(pitch, yaw, roll);
        double scale = Math.toDegrees(1);
        return MathUtil.getEulerAngleYXZ(smoothedCameraState.toRotationMatrix(new Matrix3f())).multiply(scale, -scale, scale);
    }

    public static Vec3 getCameraPos(Vec3 vec) {
        OffsetConfig offsets = currentOffsets();
        if (offsets == null) return vec;
        return new Vec3(offsets.bindX ? cameraPos.x() : vec.x(), offsets.bindY ? cameraPos.y() : vec.y(), offsets.bindZ ? cameraPos.z() : vec.z());
    }

    public static void setCameraPos(Vec3 vec) {
        cameraPos = vec;
    }

    public static void computeCamera(Minecraft client, float partialTicks) {
        Entity entity = client.getCameraEntity();
        boolean invisible = entity.isInvisible();
        entity.setInvisible(false);
        RealCameraAPI.setRenderInCompute(true);
        BindingResult result;
        try (var ignored = EMFCompat.preserve(entity)) {
            result = RealCameraAPI.computeResult(client, partialTicks);
        } catch (Exception e) {
            failureFrames++;
            if (failureFrames < 60) {
                return;
            }
            throw e;
        } finally {
            entity.setInvisible(invisible);
            RealCameraAPI.setRenderInCompute(false);
        }
        if (result != null) {
            lastCameraState = ConfigFile.bindTargets().offsets(result.id()).applyTo(result.referenceFrame(), false);
            currentTarget = result.id();
            failureFrames = 0;
        } else {
            failureFrames++;
            Player player = client.player;
            int retentionFrames = ConfigFile.config().binding.bindResultRetentionFrames;
            if (!ConfigFile.config().binding.hideFailureMessage && failureFrames == retentionFrames + 1 && player != null) {
                player.displayClientMessage(LocUtil.MESSAGE("bindingFailed", LocUtil.MOD_NAME(), LocUtil.MODEL_VIEW_TITLE(), KeyMappings.MODEL_VIEW_SCREEN.getTranslatedKeyMessage()), false);
            }
            if (currentTarget == null || failureFrames > retentionFrames) {
                currentTarget = null;
                lastCameraState = ReferenceFrame.IDENTITY;
                active = false;
                return;
            }
        }
        smoothedCameraState = smoothedCameraState.interpolate(lastCameraState,
                1 - ConfigFile.config().binding.displacementSmoothFactor,
                1 - ConfigFile.config().binding.rotationSmoothFactor);
    }

    public static void renderCameraEntity(Minecraft client, float partialTicks, MultiBufferSource bufferSource) {
        if (currentTarget == null) return;
        RenderConfig renderConfig = ConfigFile.bindTargets().renderConfig(currentTarget);
        Vec3 targetEulerAngle = MathUtil.getEulerAngleYXZ(lastCameraState.toRotationMatrix(new Matrix3f()));
        Matrix4f invertedCameraPose = new Matrix4f()
                .rotateZ((float) targetEulerAngle.z())
                .rotateX((float) targetEulerAngle.x())
                .rotateY((float) (Math.PI - targetEulerAngle.y()))
                .transpose()
                .invert()
                .translate(Vec3.ZERO.subtract(lastCameraState.origin()).toVector3f());
        PoseStack poseStack = new PoseStack();
        poseStack.last().pose().mul(invertedCameraPose);
        poseStack.last().normal().mul(new Matrix3f(invertedCameraPose));
        Entity entity = client.getCameraEntity();
        EntityRenderDispatcher dispatcher = client.getEntityRenderDispatcher();
        vertexCatcher.clear();
        dispatcher.render(entity, 0, 0, 0, Mth.lerp(partialTicks, entity.yRotO, entity.getYRot()), partialTicks, poseStack, vertexCatcher, dispatcher.getPackedLightCoords(entity, partialTicks));
        final float depth = renderConfig.disablingDepth;
        for (var identifiedBuffer : vertexCatcher.collectBuffers()) {
            RenderConfig.DisableCache disables = renderConfig.disableCache(identifiedBuffer.textureId());
            if (disables.disableAll()) continue;
            var buffer = bufferSource.getBuffer(identifiedBuffer.renderType());
            if (!identifiedBuffer.renderType().canConsolidateConsecutiveGeometry()) {
                for (var vertex : identifiedBuffer) vertex.render(buffer);
                continue;
            }
            for (var primitive : identifiedBuffer.primitives()) {
                int size = primitive.vertexCount();
                for (int i = 0; i < size; i++) {
                    var vertex = primitive.vertex(i);
                    if (vertex.z() > -depth)
                        continue;
                    if (disables.disable(vertex.u(), vertex.v())) continue;
                    for (int j = 0; j < size; j++) primitive.vertex(j).render(buffer);
                    break;
                }
            }
        }
    }

    private static BindingResult computeResult(BindingContext context) {
        Minecraft client = context.client();
        Entity entity = client.getCameraEntity();
        EntityRenderDispatcher dispatcher = client.getEntityRenderDispatcher();
        float partialTicks = context.partialTicks();
        vertexCatcher.clear();
        dispatcher.render(entity, 0, 0, 0, Mth.lerp(partialTicks, entity.yRotO, entity.getYRot()), partialTicks, new PoseStack(), vertexCatcher, dispatcher.getPackedLightCoords(entity, partialTicks));
        for (var buffer : vertexCatcher.collectBuffers()) {
            for (var target : context.targets(buffer.textureId())) {
                LookupContext lookup = new LookupContext(target.config());
                lookup.find(buffer, LookupContext.LookupMode.CACHE_THEN_SCAN);
                ReferenceFrame frame = lookup.tryBuild();
                if (frame != null) return context.result(target.path(), frame);
            }
        }
        return null;
    }
}
