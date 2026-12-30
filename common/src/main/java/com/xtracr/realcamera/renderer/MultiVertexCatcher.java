package com.xtracr.realcamera.renderer;

import com.google.common.collect.ImmutableMap;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferBuilder.RenderedBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SortedMap;

public interface MultiVertexCatcher extends MultiBufferSource {
    static MultiVertexCatcher create() {
        return new MeshCatcher();
    }

    void clear();

    Iterable<IdentifiedVertexBuffer> collectBuffers();

    /** Only Real Camera owns these builders. Leave other consumers on YSM's normal GPU path. */
    final class CaptureBuilder extends BufferBuilder {
        private CaptureBuilder(int size) {
            super(size);
        }
    }

    class MeshCatcher extends MultiBufferSource.BufferSource implements MultiVertexCatcher {
        protected final SortedMap<RenderType, BufferBuilder> startedBuilders = new Object2ObjectLinkedOpenHashMap<>();
        private final SortedMap<RenderType, BufferBuilderPool> bufferPools = new Object2ObjectLinkedOpenHashMap<>();
        private final List<RenderedBuffer> caughtMeshes = new ArrayList<>();
        private final List<IdentifiedVertexBuffer> buffers = new ArrayList<>();

        protected MeshCatcher() {
            super(new BufferBuilder(0), ImmutableMap.of());
        }

        @Override
        public @NotNull VertexConsumer getBuffer(RenderType renderType) {
            BufferBuilder bufferBuilder = startedBuilders.get(renderType);
            if (bufferBuilder != null) {
                endBatch(renderType, bufferBuilder);
            }
            bufferBuilder = acquireBuilder(renderType);
            startedBuilders.put(renderType, bufferBuilder);
            bufferBuilder.begin(renderType.mode(), renderType.format());
            return bufferBuilder;
        }

        private @NotNull BufferBuilder acquireBuilder(RenderType renderType) {
            return bufferPools.computeIfAbsent(renderType, type -> new BufferBuilderPool(type.bufferSize())).getBuffer();
        }

        @Override
        public void clear() {
            startedBuilders.clear();
            for (RenderedBuffer meshData : caughtMeshes) {
                meshData.release();
            }
            caughtMeshes.clear();
            buffers.clear();
            bufferPools.values().forEach(BufferBuilderPool::release);
        }

        @Override
        public Iterable<IdentifiedVertexBuffer> collectBuffers() {
            endBatch();
            return buffers;
        }

        @Override
        public void endBatch() {
            for (RenderType renderType : bufferPools.keySet()) {
                endBatch(renderType);
            }
        }

        @Override
        public void endBatch(RenderType renderType) {
            BufferBuilder bufferBuilder = startedBuilders.remove(renderType);
            if (bufferBuilder != null) {
                endBatch(renderType, bufferBuilder);
            }
        }

        protected void endBatch(RenderType renderType, BufferBuilder bufferBuilder) {
            RenderedBuffer meshData = bufferBuilder.end();
            caughtMeshes.add(meshData);
            buffers.add(new IdentifiedVertexBuffer(renderType, meshData, buffers.size()));
        }

        private static class BufferBuilderPool {
            private final int bufferSize;
            private BufferBuilder[] pool = new BufferBuilder[0];
            private int next = 0;

            public BufferBuilderPool(int bufferSize) {
                this.bufferSize = bufferSize;
            }

            public BufferBuilder getBuffer() {
                BufferBuilder bufferBuilder;
                if (next < pool.length) {
                    bufferBuilder = pool[next++];
                } else {
                    pool = Arrays.copyOf(pool, pool.length + 1);
                    pool[next++] = bufferBuilder = new CaptureBuilder(bufferSize);
                }
                return bufferBuilder;
            }

            public void release() {
                next = 0;
            }
        }
    }
}
