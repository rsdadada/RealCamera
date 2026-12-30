package com.xtracr.realcamera.mixin;

import com.xtracr.realcamera.qa.ClientProbe;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class ClientProbeMixin {
    @Unique private boolean realcamera$labelled;
    @Inject(method = "runTick", at = @At("RETURN"))
    private void realcamera$probe(CallbackInfo ci) {
        Minecraft game = (Minecraft) (Object) this;
        if (!realcamera$labelled && game.player != null && game.player.tickCount >= 10) {
            game.getWindow().setTitle("Real Camera QA | Development client");
            realcamera$labelled = true;
        }
        ClientProbe.afterFrame(game);
    }
}
