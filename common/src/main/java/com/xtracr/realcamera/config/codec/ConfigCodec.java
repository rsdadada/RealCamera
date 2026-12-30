package com.xtracr.realcamera.config.codec;

import com.xtracr.realcamera.config.BindTarget;
import com.xtracr.realcamera.config.binding.OffsetConfig;
import com.xtracr.realcamera.config.binding.RenderConfig;
import com.xtracr.realcamera.config.binding.TargetConfig;
import com.xtracr.realcamera.config.binding.UVRectangle;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** The 710 wire format for versions without the seven- and eight-field StreamCodec overloads. */
public final class ConfigCodec {
    static BindTarget decode(FriendlyByteBuf buffer) {
        ResourceLocation id = ResourceLocation.parse(buffer.readUtf());
        var target = new TargetConfig(buffer.readUtf(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
        var render = new RenderConfig(buffer.readFloat(), readDisables(buffer));
        return new BindTarget(id, target, render, readOffsets(buffer), buffer.readVarInt());
    }

    static OffsetConfig readOffsets(FriendlyByteBuf buffer) {
        int flags = buffer.readByte();
        var offsets = new OffsetConfig(buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
        offsets.bindX = (flags & 1) != 0;
        offsets.bindY = (flags & 2) != 0;
        offsets.bindZ = (flags & 4) != 0;
        offsets.bindRotation = (flags & 8) != 0;
        return offsets;
    }

    static List<RenderConfig.DisableConfig> readDisables(FriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        var disables = new ArrayList<RenderConfig.DisableConfig>();
        for (int i = 0; i < count; i++) {
            String name = buffer.readUtf();
            String texture = buffer.readUtf();
            boolean all = buffer.readBoolean();
            int size = buffer.readVarInt();
            var rectangles = new ArrayList<UVRectangle>();
            for (int j = 0; j < size; j++) {
                rectangles.add(new UVRectangle(buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat()));
            }
            disables.add(new RenderConfig.DisableConfig(name, texture, all, rectangles));
        }
        return disables;
    }

    static void encode(FriendlyByteBuf buffer, BindTarget target) {
        buffer.writeUtf(target.id().toString());
        var config = target.targetConfig();
        buffer.writeUtf(config.textureId());
        buffer.writeFloat(config.forwardU()).writeFloat(config.forwardV());
        buffer.writeFloat(config.upwardU()).writeFloat(config.upwardV());
        buffer.writeFloat(config.posU()).writeFloat(config.posV());
        var render = target.renderConfig();
        buffer.writeFloat(render.disablingDepth);
        buffer.writeVarInt(render.disableConfigs().size());
        for (var disable : render.disableConfigs()) {
            buffer.writeUtf(disable.name());
            buffer.writeUtf(disable.textureId());
            buffer.writeBoolean(disable.disableAll());
            buffer.writeVarInt(disable.rectangles().size());
            for (var rect : disable.rectangles()) {
                buffer.writeFloat(rect.uMin()).writeFloat(rect.vMin()).writeFloat(rect.uMax()).writeFloat(rect.vMax());
            }
        }
        var offsets = target.offsets();
        buffer.writeByte((offsets.bindX ? 1 : 0) | (offsets.bindY ? 2 : 0)
                | (offsets.bindZ ? 4 : 0) | (offsets.bindRotation ? 8 : 0));
        buffer.writeFloat(offsets.scale).writeFloat(offsets.x).writeFloat(offsets.y).writeFloat(offsets.z);
        buffer.writeFloat(offsets.pitch).writeFloat(offsets.yaw).writeFloat(offsets.roll);
        buffer.writeVarInt(target.priority());
    }
}
