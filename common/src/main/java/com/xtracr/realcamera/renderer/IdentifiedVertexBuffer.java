package com.xtracr.realcamera.renderer;

import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xtracr.realcamera.renderer.state.ModelSnapshot;
import com.xtracr.realcamera.renderer.state.Primitive;
import com.xtracr.realcamera.renderer.state.VertexData;
import com.xtracr.realcamera.util.RenderTypeCache;
import net.minecraft.client.renderer.rendertype.RenderType;

public final class IdentifiedVertexBuffer extends BuiltIterableBuffer implements AutoCloseable {
    private final MeshData meshData;

    private IdentifiedVertexBuffer(RenderType renderType, String textureId, MeshData meshData, VertexFormat format) {
        super(renderType, textureId, meshData, format);
        this.meshData = meshData;
    }

    public static IdentifiedVertexBuffer create(RenderType renderType, MeshData meshData) {
        return create(renderType, meshData, renderType.format());
    }

    static IdentifiedVertexBuffer create(RenderType renderType, MeshData meshData, VertexFormat format) {
        return new IdentifiedVertexBuffer(renderType, RenderTypeCache.getTextureId(renderType), meshData, format);
    }

    @Override
    public void close() {
        meshData.close();
    }

    /**
     * Primitives share the snapshot's immutable vertices.
     */
    public ModelSnapshot snapshot() {
        VertexData[] vertices = stream().map(VertexData::asImmutable).toArray(VertexData[]::new);
        Primitive[] primitives = new Primitive[primitiveCount];
        for (int i = 0, k = 0; i < primitiveCount; i++, k += primitiveStride) {
            VertexData first = vertices[startWithFirst ? 0 : k];
            primitives[i] = switch (primitiveLength) {
                case 1 -> Primitive.immutablePoint(first);
                case 2 -> Primitive.immutableLine(first, vertices[k + 1]);
                case 3 -> Primitive.immutableTriangle(first, vertices[k + 1], vertices[k + 2]);
                case 4 -> Primitive.immutableQuad(first, vertices[k + 1], vertices[k + 2], vertices[k + 3]);
                default -> throw new IllegalStateException("Unsupported primitive vertex count: " + primitiveLength);
            };
        }
        return new ModelSnapshot(renderType(), textureId(), vertices, primitives);
    }
}
