package com.xtracr.realcamera.config.codec;

import com.mojang.serialization.DataResult;
import com.xtracr.realcamera.config.BindTarget;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

import java.util.function.Function;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

public final class CodecDispatcher {
    static final short CURRENT_VERSION = 710;
    static final Map<Short, Function<FriendlyByteBuf, BindTarget>> CODECS = Map.ofEntries(
            Map.entry((short) 703, ConfigDecoder703::decode),
            Map.entry(CURRENT_VERSION, ConfigCodec::decode)
    );

    public static BindTarget readWithVersion(ByteBuf buffer) {
        short version = buffer.readShort();
        Function<FriendlyByteBuf, BindTarget> decoder = CODECS.get(version);
        if (decoder == null) throw new IllegalArgumentException("Incompatible version: " + version);
        return decoder.apply(new FriendlyByteBuf(buffer));
    }

    public static void writeWithVersion(ByteBuf buffer, BindTarget target) {
        buffer.writeShort(CURRENT_VERSION);
        ConfigCodec.encode(new FriendlyByteBuf(buffer), target);
    }

    public static DataResult<BindTarget> fromCompressedBase64(String base64) {
        ByteBuf buffer = null;
        try {
            byte[] compressed = Base64.getDecoder().decode(base64);
            try (InflaterInputStream stream = new InflaterInputStream(new ByteArrayInputStream(compressed))) {
                buffer = Unpooled.wrappedBuffer(stream.readAllBytes());
            }
            return DataResult.success(readWithVersion(buffer));
        } catch (Exception e) {
            return DataResult.error(() -> e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            if (buffer != null) buffer.release();
        }
    }

    public static DataResult<String> toCompressedBase64(BindTarget target) {
        ByteBuf buffer = Unpooled.buffer();
        try {
            writeWithVersion(buffer, target);
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.getBytes(buffer.readerIndex(), bytes);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
            try (DeflaterOutputStream stream = new DeflaterOutputStream(output, deflater)) {
                stream.write(bytes);
            } finally {
                deflater.end();
            }
            return DataResult.success(Base64.getEncoder().encodeToString(output.toByteArray()));
        } catch (Exception e) {
            return DataResult.error(() -> e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            buffer.release();
        }
    }
}
