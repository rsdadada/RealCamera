package com.xtracr.realcamera.renderer;

import com.mojang.blaze3d.vertex.BufferBuilder.RenderedBuffer;
import com.xtracr.realcamera.util.RenderTypeCache;
import net.minecraft.client.renderer.RenderType;

/**
 * Render identity for a captured buffer. Keep textureId() on this class so
 * existing skin mods can alias it for both binding and head masking.
 */
public abstract class BuiltIterableBuffer extends IterableVertexBuffer implements IdentifiedGeometry {
    private final RenderTypeCache.PrimitiveLayoutKey layout;
    private final String textureId;

    BuiltIterableBuffer(RenderType renderType, RenderedBuffer meshData, int ordinal) {
        super(meshData);
        var state = meshData.drawState();
        this.layout = new RenderTypeCache.PrimitiveLayoutKey(renderType, state.format(), state.mode(), state.vertexCount(), ordinal);
        this.textureId = RenderTypeCache.getTextureId(renderType);
    }

    public RenderTypeCache.PrimitiveLayoutKey layout() {
        return layout;
    }

    @Override
    public RenderType renderType() {
        return layout.renderType();
    }

    @Override
    public String textureId() {
        return textureId;
    }
}
