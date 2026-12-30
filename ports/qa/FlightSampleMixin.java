package com.xtracr.rcprobe.mixin;

import com.xtracr.rcprobe.FlightProbe;
import com.xtracr.realcamera.RealCameraCore;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RealCameraCore.class, remap = false)
abstract class FlightSampleMixin {
    @Inject(method = "computeCamera", at = @At("HEAD"))
    private static void realcamera$beforeCompute(CallbackInfo ci) {
        FlightProbe.beforeSample();
    }

    @Inject(method = "computeCamera", at = @At("RETURN"))
    private static void realcamera$afterCompute(CallbackInfo ci) {
        FlightProbe.afterSample();
    }
}
