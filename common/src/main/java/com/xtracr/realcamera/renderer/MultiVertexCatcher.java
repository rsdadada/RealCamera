package com.xtracr.realcamera.renderer;

import com.mojang.blaze3d.vertex.*;
import com.xtracr.realcamera.compat.EMFCompat;
import com.xtracr.realcamera.mixin.accessor.BufferBuilderAccessor;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

public final class MultiVertexCatcher implements AutoCloseable {
    private final SubmitNodeStorage storage = new SubmitNodeStorage();
    private final ByteBufferBuilder stagingBuffer = new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE);
    private final List<IdentifiedVertexBuffer> caughtMeshes = new ArrayList<>();
    private final Consumer<SubmitNode>[] handlers;
    @Nullable
    private BufferBuilder currentBuilder;
    @Nullable
    private RenderType currentType;

    @SuppressWarnings("unchecked")
    private MultiVertexCatcher() {
        int[] featureIds = {ModelFeatureRenderer.TYPE.id(), CustomFeatureRenderer.TYPE.id()};
        handlers = new Consumer[Arrays.stream(featureIds).max().orElseThrow() + 1];
        handlers[ModelFeatureRenderer.TYPE.id()] = this::captureModel;
        handlers[CustomFeatureRenderer.TYPE.id()] = this::captureCustom;
    }

    public static MultiVertexCatcher create() {
        return new MultiVertexCatcher();
    }

    // Use the same setup and model context as vanilla and ETF, with our own vertex sink.
    private final ModelFeatureRenderer modelRenderer = new ModelFeatureRenderer() {
        @Override
        protected @NonNull VertexConsumer getVertexBuilder(@NonNull RenderType type) {
            return prepareBuffer(type);
        }
    };

    public void submit(EntityRenderDispatcher dispatcher, Entity entity, EntityRenderState state, CameraRenderState camera,
                       PoseStack poseStack, SubmitNodeCollector collector) {
        // Submission may evaluate an intermediate pose. Only the final draw advances the animation.
        try (var ignored = EMFCompat.preserve(entity)) {
            dispatcher.submit(state, camera, 0, 0, 0, poseStack, collector);
        }
    }

    public void submit(EntityRenderDispatcher dispatcher, Entity entity, EntityRenderState state, PoseStack poseStack) {
        submit(dispatcher, entity, state, new CameraRenderState(), poseStack, initCollector());
    }

    public SubmitNodeCollector initCollector() {
        clear();
        return storage;
    }

    public void clear() {
        discard();
        storage.getSubmitsPerOrder().clear();
    }

    @Override
    public void close() {
        clear();
        stagingBuffer.close();
    }

    public Iterable<IdentifiedVertexBuffer> collectBuffers() {
        if (!storage.getSubmitsPerOrder().isEmpty()) {
            storage.drainPhases(phase -> phase.sortInto((submitNode, _) -> renderSubmit(submitNode)));
            finishCurrentBuilder();
        }
        return caughtMeshes;
    }

    private void renderSubmit(SubmitNode submitNode) {
        int id = submitNode.featureType().id();
        if (id < handlers.length) {
            Consumer<SubmitNode> handler = handlers[id];
            if (handler != null) handler.accept(submitNode);
        }
    }

    private void captureModel(SubmitNode submitNode) {
        modelRenderer.prepareModel((ModelFeatureRenderer.Submit<?>) submitNode);
    }

    private void captureCustom(SubmitNode submitNode) {
        CustomFeatureRenderer.Submit submit = (CustomFeatureRenderer.Submit) submitNode;
        VertexConsumer buffer = prepareBuffer(submit.renderType());
        submit.customGeometryRenderer().render(submit.pose(), buffer);
    }

    private VertexConsumer prepareBuffer(RenderType renderType) {
        if (currentBuilder != null && currentType == renderType && renderType.canConsolidateConsecutiveGeometry()) {
            return currentBuilder;
        }
        finishCurrentBuilder();
        currentType = renderType;
        currentBuilder = CaptureBuffer.create(stagingBuffer, renderType);
        return currentBuilder;
    }

    private void finishCurrentBuilder() {
        if (currentBuilder != null) {
            MeshData mesh = currentBuilder.build();
            if (mesh != null) {
                // Since 26.4 MeshData no longer retains the vertex format. The
                // shader pipeline may use a different stride from the CPU buffer.
                VertexFormat format = ((BufferBuilderAccessor) (Object) currentBuilder).getFormat();
                caughtMeshes.add(IdentifiedVertexBuffer.create(currentType, mesh, format));
            }
            currentBuilder = null;
            currentType = null;
        }
    }

    private void discard() {
        finishCurrentBuilder();
        for (var buffer : caughtMeshes) buffer.close();
        caughtMeshes.clear();
        stagingBuffer.discard();
    }
}
