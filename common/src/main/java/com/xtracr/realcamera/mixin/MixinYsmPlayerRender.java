package com.xtracr.realcamera.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.xtracr.realcamera.renderer.MultiVertexCatcher;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.elfmcys.yesstevemodel.client.event.ReplacePlayerRenderEvent", remap = false)
abstract class MixinYsmPlayerRender {
    @ModifyExpressionValue(method = {"onRenderPlayerPre", "lambda$onRenderPlayerPre$0"}, require = 0, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/client/renderer/RenderBuffers;bufferSource()Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"))
    private static MultiBufferSource.BufferSource realcamera$capturePlayer(MultiBufferSource.BufferSource original) {
        var capture = MultiVertexCatcher.directBuffer();
        return capture == null ? original : capture;
    }
}
