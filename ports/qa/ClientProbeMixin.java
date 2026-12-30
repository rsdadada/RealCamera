package com.xtracr.realcamera.mixin;

import com.xtracr.realcamera.qa.ClientProbe;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class ClientProbeMixin {
    @Inject(method = "runTick", at = @At("RETURN"))
    private void realcamera$probe(CallbackInfo ci) {
        ClientProbe.afterFrame((Minecraft) (Object) this);
    }
}
