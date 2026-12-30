package com.xtracr.rcprobe.mixin;

import com.xtracr.rcprobe.YsmProbe;
import com.xtracr.realcamera.gui.ModelAnalyser;
import com.xtracr.realcamera.renderer.state.ModelSnapshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.List;

@Mixin(value = ModelAnalyser.class, remap = false)
abstract class YsmPreviewMixin {
    @Inject(method = "captureModel", at = @At("RETURN"), require = 0)
    private void realcamera$sample(CallbackInfoReturnable<List<ModelSnapshot>> result) {
        YsmProbe.observe(result.getReturnValue());
    }
}
