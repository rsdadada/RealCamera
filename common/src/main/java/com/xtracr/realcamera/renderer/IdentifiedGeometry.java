package com.xtracr.realcamera.renderer;

import com.xtracr.realcamera.util.RenderTypeCache;
import net.minecraft.client.renderer.RenderType;

public interface IdentifiedGeometry extends VertexGeometry {
    RenderType renderType();

    String textureId();

    default boolean containsTextureId(String textureId) {
        return RenderTypeCache.matchesTexture(textureId(), textureId);
    }
}
