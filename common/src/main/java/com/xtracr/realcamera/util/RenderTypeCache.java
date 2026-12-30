package com.xtracr.realcamera.util;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.xtracr.realcamera.mixin.accessor.CompositeRenderTypeAccessor;
import com.xtracr.realcamera.mixin.accessor.CompositeStateAccessor;
import com.xtracr.realcamera.mixin.accessor.EmptyTextureStateShardAccessor;
import com.xtracr.realcamera.renderer.IdentifiedGeometry;
import com.xtracr.realcamera.renderer.IdentifiedVertexBuffer;
import com.xtracr.realcamera.renderer.state.VertexData.UV;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

public final class RenderTypeCache {
    private static final LoadingCache<RenderType, String> TEXTURE_ID_CACHE = CacheBuilder.newBuilder()
            .maximumSize(64)
            .expireAfterAccess(60, TimeUnit.SECONDS)
            .build(new TextureIdCacheLoader());
    private static final LoadingCache<PrimitiveLayoutKey, Object2IntMap<UV>> PRIMITIVE_CACHE = CacheBuilder.newBuilder()
            .maximumSize(256)
            .expireAfterAccess(60, TimeUnit.SECONDS)
            .build(new PrimitiveCacheLoader());

    // 1.19 and 1.19.1 store the two default skins outside entity/player/.
    // Keep accepting the portable target pattern and exact custom texture names.
    public static boolean matchesTexture(String actual, String pattern) {
        return actual.contains(pattern) || (pattern.equals("minecraft:textures/entity/player/")
                && (actual.equals("minecraft:textures/entity/steve.png") || actual.equals("minecraft:textures/entity/alex.png")));
    }

    public static String getTextureId(RenderType renderType) {
        return TEXTURE_ID_CACHE.getUnchecked(renderType);
    }

    public static @Nullable Object2IntMap<UV> getPrimitiveCache(IdentifiedGeometry geometry) {
        return geometry instanceof IdentifiedVertexBuffer buffer ? PRIMITIVE_CACHE.getIfPresent(buffer.layout()) : null;
    }

    public static void cachePrimitive(IdentifiedGeometry geometry, UV uv, int primitiveIndex) {
        if (geometry instanceof IdentifiedVertexBuffer buffer)
            PRIMITIVE_CACHE.getUnchecked(buffer.layout()).put(uv, primitiveIndex);
    }

    private static class TextureIdCacheLoader extends CacheLoader<RenderType, String> {
        @Override
        public @NotNull String load(@NotNull RenderType renderType) {
            try {
                RenderType.CompositeState state = ((CompositeRenderTypeAccessor) (Object) renderType).invokeState();
                RenderStateShard.EmptyTextureStateShard textureState = ((CompositeStateAccessor) (Object) state).getTextureState();
                Optional<ResourceLocation> textureId = ((EmptyTextureStateShardAccessor) (Object) textureState).invokeCutoutTexture();
                if (textureId.isPresent()) return textureId.get().toString();
            } catch (ClassCastException | NullPointerException ignored) {
            }
            return renderType.toString();
        }
    }

    public record PrimitiveLayoutKey(RenderType renderType, VertexFormat format, VertexFormat.Mode mode,
                                     int vertexCount, int meshOrdinal) {}

    private static class PrimitiveCacheLoader extends CacheLoader<PrimitiveLayoutKey, Object2IntMap<UV>> {
        @Override
        public @NotNull Object2IntMap<UV> load(@NotNull PrimitiveLayoutKey layoutKey) {
            Object2IntOpenHashMap<UV> map = new Object2IntOpenHashMap<>(4);
            map.defaultReturnValue(-1);
            return map;
        }
    }
}
