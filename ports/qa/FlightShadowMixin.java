package com.xtracr.rcprobe.mixin;

import com.xtracr.rcprobe.FlightProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Observe the enclosing pass so the counters include any cleanup performed by ShadowRenderer.
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.IrisRenderingPipeline", remap = false)
abstract class FlightShadowMixin {
    @Inject(method = "renderShadows", at = @At("HEAD"))
    private void realcamera$beforeShadows(CallbackInfo ci) {
        FlightProbe.beforeShadow();
    }

    @Inject(method = "renderShadows", at = @At("RETURN"))
    private void realcamera$afterShadows(CallbackInfo ci) {
        FlightProbe.afterShadow();
    }
}
