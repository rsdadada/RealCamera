package com.xtracr.realcamera.gui.components;

import com.xtracr.realcamera.util.LocUtil;
import com.xtracr.realcamera.util.MathUtil;
import net.minecraft.client.gui.Font;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

public final class NumberWidgetPair extends AbstractWidget {
    private final DoubleSlider slider;
    private final NumberField<Float> field;
    private boolean useSlider;

    public NumberWidgetPair(Font font, String translationKey, int width, int height, float min, float max) {
        super(0, 0, width, height, Component.empty());
        this.slider = new DoubleSlider(width, height, 0, min, max, d -> LocUtil.MODEL_VIEW_WIDGET(translationKey, MathUtil.round(d, 2)));
        this.field = NumberField.ofFloat(font, width - 2, height - 2, 0, null).setMin(min).setMax(max);
        setUseSlider(true);
    }

    public void setNumber(float value) {
        slider.setNumber(value);
        field.setNumber(value);
    }

    public float getNumber() {
        return isUseSlider() ? (float) slider.getNumber() : field.getNumber();
    }

    public void setUseSlider(boolean useSlider) {
        this.useSlider = useSlider;
        slider.active = useSlider;
        field.active = !useSlider;
    }

    public boolean isUseSlider() {
        return useSlider;
    }

    public void syncAndSwitch(boolean useSlider) {
        setUseSlider(useSlider);
        if (useSlider) slider.setNumber(field.getNumber());
        else field.setNumber((float) slider.getNumber());
    }

    private AbstractWidget getActiveWidget() {
        return isUseSlider() ? slider : field;
    }

    public void positionChildren() {
        slider.x = field.x = x;
        slider.y = field.y = y;
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        slider.setWidth(width);
        field.setWidth(width - 2);
    }

    @Override
    public void renderButton(PoseStack graphics, int mouseX, int mouseY, float deltaTick) {
        getActiveWidget().render(graphics, mouseX, mouseY, deltaTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return getActiveWidget().mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return getActiveWidget().mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return getActiveWidget().mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return getActiveWidget().mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return getActiveWidget().keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        return getActiveWidget().charTyped(chr, modifiers);
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        slider.setFocused(focused && useSlider);
        field.setFocus(focused && !useSlider);
    }

    @Override
    public void updateNarration(NarrationElementOutput output) {
        getActiveWidget().updateNarration(output);
    }
}
