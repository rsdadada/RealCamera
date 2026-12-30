package com.xtracr.realcamera.api;

import com.xtracr.realcamera.util.ReferenceFrame;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * A successful, unadjusted frame relative to the camera entity's render origin.
 */
public record BindingResult(ResourceLocation id, ReferenceFrame referenceFrame) {
    public BindingResult {
        Objects.requireNonNull(id);
        Objects.requireNonNull(referenceFrame);
    }
}
