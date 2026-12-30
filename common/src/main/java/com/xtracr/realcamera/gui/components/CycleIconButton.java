package com.xtracr.realcamera.gui.components;

import net.minecraft.client.gui.GuiComponent;
import com.mojang.blaze3d.systems.RenderSystem;
import com.xtracr.realcamera.gui.GUIHelper;
import com.xtracr.realcamera.gui.LegacyLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.function.IntConsumer;

public class CycleIconButton extends AbstractButton implements LegacyLayout.Hinted {
    private LegacyLayout.Tooltip tooltip;

    public void setPosition(int x, int y) {
        this.x = x;
        this.y = y;
    }

    public void setTooltip(LegacyLayout.Tooltip tooltip) { this.tooltip = tooltip; }
    public LegacyLayout.Tooltip hint() { return tooltip; }

    protected final ResourceLocation texture;
    protected final int textureWidth, textureHeight, u, v, vOffset, size;
    @Nullable
    private IntConsumer onValueChange;
    private int value;

    public CycleIconButton(int u, int v, int value, int size) {
        this(0, 0, 16, 16, u, v, value, size);
    }

    public CycleIconButton(int x, int y, int width, int height, int u, int v, int value, int size) {
        this(x, y, width, height, u, v, height, value, size, SimpleIconButton.ICON_TEXTURE, 256, 256);
    }

    public CycleIconButton(int x, int y, int width, int height, int u, int v, int vOffset, int value, int size, ResourceLocation texture, int textureWidth, int textureHeight) {
        super(x, y, width, height, Component.empty());
        this.u = u;
        this.v = v;
        this.vOffset = vOffset;
        this.size = size;
        this.texture = texture;
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
        setValue(value);
    }

    public int getValue() {
        return value;
    }

    public void setValue(int value) {
        this.value = (value % size + size) % size;
    }

    public CycleIconButton setOnValueChange(IntConsumer onValueChange) {
        this.onValueChange = onValueChange;
        return this;
    }

    @Override
    public void onPress() {
        if (Screen.hasShiftDown()) setValue(value - 1);
        else setValue(value + 1);
        if (onValueChange != null) onValueChange.accept(value);
    }

    @Override
    public void renderButton(PoseStack graphics, int mouseX, int mouseY, float deltaTick) {
        GuiComponent.fill(graphics, x, y, x + getWidth(), y + getHeight(), 0xFF646464);
        RenderSystem.setShaderTexture(0, texture);
        GuiComponent.blit(graphics, x, y, (float) u, (float) v + value * vOffset, width, height, textureWidth, textureHeight);
        if (isHoveredOrFocused()) GUIHelper.outline(graphics, x, y, getWidth(), getHeight(), 0xFFFFFFFF);
    }

    @Override
    public void updateNarration(NarrationElementOutput builder) {
        defaultButtonNarrationText(builder);
    }
}
