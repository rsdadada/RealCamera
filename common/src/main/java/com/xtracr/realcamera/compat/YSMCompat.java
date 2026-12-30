package com.xtracr.realcamera.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.xtracr.realcamera.RealCamera;
import com.xtracr.realcamera.api.BindingContext;
import com.xtracr.realcamera.api.BindingResult;
import com.xtracr.realcamera.api.RealCameraAPI;
import com.xtracr.realcamera.renderer.MultiVertexCatcher;
import com.xtracr.realcamera.util.LookupContext;
import com.xtracr.realcamera.util.LookupContext.LookupMode;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/** YSM on 1.20.1 culls faces using the projection matrix. Keep the model in its original frame. */
public final class YSMCompat {
    private static final MultiVertexCatcher[] CATCHERS = new MultiVertexCatcher[TetrahedralProbeSet.PASS_COUNT];
    private static int preferredPassMask;

    public static void register() {
        for (int i = 0; i < CATCHERS.length; i++) CATCHERS[i] = MultiVertexCatcher.create();
        RealCameraAPI.register(RealCamera.MOD_ID, -100, YSMCompat::computeResult);
    }

    private static @Nullable BindingResult computeResult(BindingContext context) {
        Entity entity = context.client().getCameraEntity();
        EntityRenderDispatcher dispatcher = context.client().getEntityRenderDispatcher();
        float tick = context.partialTicks();
        float yaw = Mth.lerp(tick, entity.yRotO, entity.getYRot());
        int light = dispatcher.getPackedLightCoords(entity, tick);
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        PoseStack modelView = RenderSystem.getModelViewStack();
        int[] order = TetrahedralProbeSet.prioritizedOrder(preferredPassMask);
        Map<String, Candidate> candidates = new HashMap<>();
        modelView.pushPose();
        try {
            modelView.setIdentity();
            RenderSystem.applyModelViewMatrix();
            for (int pass : order) {
                RenderSystem.setProjectionMatrix(TetrahedralProbeSet.projection(pass), VertexSorting.ORTHOGRAPHIC_Z);
                try (var ignored = EMFCompat.preserve(entity)) {
                    dispatcher.render(entity, 0, 0, 0, yaw, tick, new PoseStack(), CATCHERS[pass], light);
                }
                BindingResult result = find(context, candidates, pass, LookupMode.CACHE_ONLY);
                if (result != null) return result;
            }
            for (int pass : order) {
                BindingResult result = find(context, candidates, pass, LookupMode.SCAN_ONLY);
                if (result != null) return result;
            }
            return null;
        } finally {
            try {
                for (var catcher : CATCHERS) catcher.clear();
            } finally {
                try {
                    modelView.popPose();
                    RenderSystem.applyModelViewMatrix();
                } finally {
                    RenderSystem.setProjectionMatrix(projection, sorting);
                }
            }
        }
    }

    private static @Nullable BindingResult find(BindingContext context, Map<String, Candidate> candidates, int pass, LookupMode mode) {
        for (var buffer : CATCHERS[pass].collectBuffers()) {
            for (var target : context.targets(buffer.textureId())) {
                Candidate candidate = candidates.computeIfAbsent(target.path(), key -> new Candidate(target));
                LookupContext lookup = candidate.lookup;
                var position = lookup.positionPrimitive();
                var forward = lookup.forwardPrimitive();
                var up = lookup.upwardPrimitive();
                lookup.find(buffer, mode);
                if (position != lookup.positionPrimitive() || forward != lookup.forwardPrimitive() || up != lookup.upwardPrimitive()) {
                    candidate.mask |= 1 << pass;
                }
                var frame = lookup.tryBuild();
                if (frame != null) {
                    preferredPassMask = candidate.mask;
                    return context.result(target.path(), frame);
                }
            }
        }
        return null;
    }

    private static final class Candidate {
        final LookupContext lookup;
        int mask;

        Candidate(BindingContext.Target target) {
            this.lookup = new LookupContext(target.config());
        }
    }
}
