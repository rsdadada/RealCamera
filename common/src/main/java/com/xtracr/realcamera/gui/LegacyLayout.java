package com.xtracr.realcamera.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.xtracr.realcamera.gui.components.NumberWidgetPair;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.function.Consumer;

/** The two fixed 92-pixel control panels used before vanilla introduced layout widgets. */
public final class LegacyLayout {
    public record ScreenRectangle(int left, int top, int width, int height) {
        public int right() { return left + width; }
        public int bottom() { return top + height; }
    }

    public record Tooltip(Component text) {
        public static Tooltip create(Component text) { return new Tooltip(text); }
        public List<FormattedCharSequence> lines() { return Minecraft.getInstance().font.split(text, 260); }
    }

    public interface Hinted {
        void setTooltip(Tooltip tooltip);
        Tooltip hint();
    }

    static final class TextButton extends Button implements Hinted {
        private Tooltip tooltip;

        TextButton(Component message, int width, int height, OnPress onPress) {
            super(0, 0, width, height, message, onPress);
        }

        public void setTooltip(Tooltip tooltip) { this.tooltip = tooltip; }
        public Tooltip hint() { return tooltip; }
    }

    public static class TextField extends EditBox implements Hinted {
        private Tooltip tooltip;

        public TextField(Font font, int x, int y, int width, int height, Component message) {
            super(font, x, y, width, height, message);
        }

        public void setTooltip(Tooltip tooltip) { this.tooltip = tooltip; }
        public Tooltip hint() { return tooltip; }
    }

    static final class StringWidget extends AbstractWidget {
        private final Font font;

        void setPosition(int x, int y) {
            this.x = x;
            this.y = y;
        }

        StringWidget(int width, int height, Component message, Font font) {
            this(0, 0, width, height, message, font);
        }

        StringWidget(int x, int y, int width, int height, Component message, Font font) {
            super(x, y, width, height, message);
            this.font = font;
            active = false;
        }

        @Override
        public void renderButton(PoseStack stack, int mouseX, int mouseY, float partialTick) {
            drawCenteredString(stack, font, getMessage(), x + width / 2, y + (height - font.lineHeight) / 2, 0xFFFFFF);
        }

        @Override
        public void updateNarration(NarrationElementOutput output) {
        }
    }

    record Padding(int left, int top) {
        static final Padding NORMAL = new Padding(4, 2);
    }

    static final class Rows {
        private final int left, top, columns;
        private final Consumer<AbstractWidget> add;
        private int index;

        Rows(int left, int top, int columns, Consumer<AbstractWidget> add) {
            this.left = left;
            this.top = top;
            this.columns = columns;
            this.add = add;
        }

        <T extends AbstractWidget> T addChild(T widget) { return addChild(widget, 1, Padding.NORMAL); }

        <T extends AbstractWidget> T addChild(T widget, int span) { return addChild(widget, span, Padding.NORMAL); }

        <T extends AbstractWidget> T addChild(T widget, Padding pad) { return addChild(widget, 1, pad); }

        <T extends AbstractWidget> T addChild(T widget, int span, Padding pad) {
            if (index % columns + span > columns) index += columns - index % columns;
            widget.x = left + index % columns * 92 / columns + pad.left();
            widget.y = top + index / columns * 20 + pad.top();
            if (widget instanceof NumberWidgetPair pair) pair.positionChildren();
            index += span;
            add.accept(widget);
            return widget;
        }
    }
}
