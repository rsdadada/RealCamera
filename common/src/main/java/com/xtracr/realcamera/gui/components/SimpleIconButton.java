package com.xtracr.realcamera.gui.components;

import net.minecraft.client.gui.GuiComponent;
import com.mojang.blaze3d.systems.RenderSystem;
import com.xtracr.realcamera.gui.GUIHelper;
import com.xtracr.realcamera.gui.LegacyLayout;
import com.xtracr.realcamera.RealCamera;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

public class SimpleIconButton extends AbstractButton implements LegacyLayout.Hinted {
    private LegacyLayout.Tooltip tooltip;

    public void setPosition(int x, int y) {
        this.x = x;
        this.y = y;
    }

    public void setTooltip(LegacyLayout.Tooltip tooltip) { this.tooltip = tooltip; }
    public LegacyLayout.Tooltip hint() { return tooltip; }

    public static final ResourceLocation ICON_TEXTURE = new ResourceLocation(RealCamera.MOD_ID, "textures/gui/icon.png");
    protected final ResourceLocation texture;
    protected final int textureWidth, textureHeight, u, v;
    private final Consumer<SimpleIconButton> onPress;

    public SimpleIconButton(int u, int v, Consumer<SimpleIconButton> onPress) {
        this(0, 0, 16, 16, u, v, onPress);
    }

    public SimpleIconButton(int x, int y, int width, int height, int u, int v, Consumer<SimpleIconButton> onPress) {
        this(x, y, width, height, u, v, ICON_TEXTURE, 256, 256, onPress);
    }

    public SimpleIconButton(int x, int y, int width, int height, int u, int v, ResourceLocation texture, int textureWidth, int textureHeight, Consumer<SimpleIconButton> onPress) {
        super(x, y, width, height, Component.empty());
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
        this.onPress = onPress;
        this.u = u;
        this.v = v;
        this.texture = texture;
    }

    @Override
    public void onPress() {
        onPress.accept(this);
    }

    @Override
    public void renderButton(PoseStack graphics, int mouseX, int mouseY, float deltaTick) {
        GuiComponent.fill(graphics, x, y, x + getWidth(), y + getHeight(), 0xFF646464);
        RenderSystem.setShaderTexture(0, texture);
        GuiComponent.blit(graphics, x, y, (float) u, (float) v, width, height, textureWidth, textureHeight);
        if (isHoveredOrFocused()) GUIHelper.outline(graphics, x, y, getWidth(), getHeight(), 0xFFFFFFFF);
    }

    @Override
    public void updateNarration(NarrationElementOutput builder) {
        this.defaultButtonNarrationText(builder);
    }
}
