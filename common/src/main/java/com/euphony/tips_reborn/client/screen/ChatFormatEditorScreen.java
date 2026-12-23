package com.euphony.tips_reborn.client.screen;

import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.service.PeriodicMessageFormatter;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Pure vanilla screen for editing {@link TipsRebornConfig#periodicChatFormat} with a wide
 * text input, quick-insert placeholder/color buttons, and a live formatted chat preview.
 */
public final class ChatFormatEditorScreen extends Screen {
    private static final int MAX_FORMAT_LENGTH = 256;
    private static final int MAX_CONTENT_WIDTH = 420;
    private static final int BUTTON_HEIGHT = 18;
    private static final int BOTTOM_BUTTON_HEIGHT = 20;

    private static final String[] PLACEHOLDERS = {
            "%title%",
            "%text%",
            "%category%",
            "%prefix%"
    };

    private record FormatCode(String code, ChatFormatting formatting, int swatchColor, boolean bold) {
    }

    private static final FormatCode[] FORMAT_CODES = {
            new FormatCode("&6", ChatFormatting.GOLD, 0xFFFFAA00, false),
            new FormatCode("&e", ChatFormatting.YELLOW, 0xFFFFFF55, false),
            new FormatCode("&a", ChatFormatting.GREEN, 0xFF55FF55, false),
            new FormatCode("&b", ChatFormatting.AQUA, 0xFF55FFFF, false),
            new FormatCode("&c", ChatFormatting.RED, 0xFFFF5555, false),
            new FormatCode("&d", ChatFormatting.LIGHT_PURPLE, 0xFFFF55FF, false),
            new FormatCode("&f", ChatFormatting.WHITE, 0xFFFFFFFF, false),
            new FormatCode("&7", ChatFormatting.GRAY, 0xFFAAAAAA, false),
            new FormatCode("&l", ChatFormatting.WHITE, 0xFFD8DEE9, true),
            new FormatCode("&r", ChatFormatting.GRAY, 0xFF64748B, false)
    };

    private final Screen parent;
    private String currentFormat;

    private EditBox formatBox;

    private int contentX;
    private int contentWidth;
    private int titleY;
    private int placeholdersLabelY;
    private int colorsLabelY;
    private int previewLabelY;
    private int previewBoxY;
    private int previewBoxHeight;

    private List<FormattedCharSequence> previewLines = List.of();

    public ChatFormatEditorScreen(Screen parent) {
        super(Component.translatable("gui.tips_reborn.chat_format.title"));
        this.parent = parent;
        String existing = TipsRebornConfig.get().periodicChatFormat;
        this.currentFormat = (existing == null || existing.isBlank())
                ? TipsRebornConfig.DEFAULT_PERIODIC_CHAT_FORMAT
                : existing;
    }

    @Override
    protected void init() {
        this.contentWidth = Math.max(180, Math.min(this.width - 40, MAX_CONTENT_WIDTH));
        this.contentX = (this.width - this.contentWidth) / 2;

        boolean compact = this.height < 260;
        int labelGap = compact ? 11 : 12;
        int sectionGap = compact ? 6 : 8;
        this.previewBoxHeight = compact ? 48 : 60;

        int totalHeight = 18 // title to edit box
                + 20 // edit box
                + sectionGap + labelGap + BUTTON_HEIGHT // placeholders
                + sectionGap + labelGap + BUTTON_HEIGHT // colors
                + sectionGap + labelGap + this.previewBoxHeight // preview
                + 10 + BOTTOM_BUTTON_HEIGHT; // bottom buttons

        this.titleY = Math.max(10, (this.height - totalHeight) / 2);

        int editY = this.titleY + 18;
        this.formatBox = new EditBox(
                this.font,
                this.contentX,
                editY,
                this.contentWidth,
                20,
                this.title
        );
        this.formatBox.setMaxLength(MAX_FORMAT_LENGTH);
        this.formatBox.setValue(this.currentFormat);
        this.formatBox.setResponder(value -> {
            this.currentFormat = value == null ? "" : value;
            rebuildPreview();
        });
        this.addRenderableWidget(this.formatBox);

        // Placeholder quick-insert buttons row
        this.placeholdersLabelY = editY + 20 + sectionGap;
        int placeholderBtnY = this.placeholdersLabelY + labelGap;
        int placeholderGap = 4;
        int placeholderCount = PLACEHOLDERS.length;
        int placeholderBtnW = (this.contentWidth - placeholderGap * (placeholderCount - 1)) / placeholderCount;
        int px = this.contentX;
        for (int i = 0; i < placeholderCount; i++) {
            String token = PLACEHOLDERS[i];
            int btnW = (i == placeholderCount - 1)
                    ? (this.contentX + this.contentWidth - px)
                    : placeholderBtnW;
            this.addRenderableWidget(Button.builder(
                            Component.literal(token).withStyle(ChatFormatting.AQUA),
                            btn -> insertToken(token)
                    )
                    .bounds(px, placeholderBtnY, btnW, BUTTON_HEIGHT)
                    .build());
            px += btnW + placeholderGap;
        }

        // Color & formatting quick-insert buttons row
        this.colorsLabelY = placeholderBtnY + BUTTON_HEIGHT + sectionGap;
        int colorBtnY = this.colorsLabelY + labelGap;
        int colorGap = 3;
        int colorCount = FORMAT_CODES.length;
        int colorBtnW = (this.contentWidth - colorGap * (colorCount - 1)) / colorCount;
        int cx = this.contentX;
        for (int i = 0; i < colorCount; i++) {
            FormatCode code = FORMAT_CODES[i];
            int btnW = (i == colorCount - 1)
                    ? (this.contentX + this.contentWidth - cx)
                    : colorBtnW;
            MutableComponent label = Component.literal(code.code()).withStyle(code.formatting());
            if (code.bold()) {
                label = label.withStyle(ChatFormatting.BOLD);
            }
            this.addRenderableWidget(new ColorCodeButton(
                    cx,
                    colorBtnY,
                    btnW,
                    BUTTON_HEIGHT,
                    label,
                    code.swatchColor(),
                    btn -> insertToken(code.code())
            ));
            cx += btnW + colorGap;
        }

        // Live preview box coordinates
        this.previewLabelY = colorBtnY + BUTTON_HEIGHT + sectionGap;
        this.previewBoxY = this.previewLabelY + labelGap;

        // Bottom button row: Reset | Cancel | Save
        int bottomY = Math.min(this.height - 26, this.previewBoxY + this.previewBoxHeight + 10);
        int bottomGap = 6;
        int bottomBtnW = (this.contentWidth - bottomGap * 2) / 3;
        int saveBtnW = this.contentWidth - bottomBtnW * 2 - bottomGap * 2;

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.tips_reborn.chat_format.reset"),
                        btn -> resetToDefault()
                )
                .bounds(this.contentX, bottomY, bottomBtnW, BOTTOM_BUTTON_HEIGHT)
                .build());

        this.addRenderableWidget(Button.builder(
                        CommonComponents.GUI_CANCEL,
                        btn -> this.onClose()
                )
                .bounds(this.contentX + bottomBtnW + bottomGap, bottomY, bottomBtnW, BOTTOM_BUTTON_HEIGHT)
                .build());

        this.addRenderableWidget(Button.builder(
                        CommonComponents.GUI_DONE,
                        btn -> saveAndClose()
                )
                .bounds(this.contentX + (bottomBtnW + bottomGap) * 2, bottomY, saveBtnW, BOTTOM_BUTTON_HEIGHT)
                .build());

        rebuildPreview();
        this.setInitialFocus(this.formatBox);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        graphics.centeredText(this.font, this.title, this.width / 2, this.titleY, 0xFFFFFFFF);

        graphics.text(
                this.font,
                Component.translatable("gui.tips_reborn.chat_format.placeholders"),
                this.contentX,
                this.placeholdersLabelY,
                0xFFB8C0D0,
                false
        );

        graphics.text(
                this.font,
                Component.translatable("gui.tips_reborn.chat_format.colors"),
                this.contentX,
                this.colorsLabelY,
                0xFFB8C0D0,
                false
        );

        graphics.text(
                this.font,
                Component.translatable("gui.tips_reborn.chat_format.preview"),
                this.contentX,
                this.previewLabelY,
                0xFFB8C0D0,
                false
        );

        renderPreviewBox(graphics);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    private void renderPreviewBox(GuiGraphicsExtractor graphics) {
        int x = this.contentX;
        int y = this.previewBoxY;
        int w = this.contentWidth;
        int h = this.previewBoxHeight;

        graphics.fill(x, y, x + w, y + h, 0xB8000000);
        graphics.outline(x, y, w, h, 0xFF3A4252);

        int padX = 8;
        int padY = 6;
        graphics.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        int lineY = y + padY;
        int lineStep = this.font.lineHeight + 2;
        for (FormattedCharSequence line : this.previewLines) {
            graphics.text(this.font, line, x + padX, lineY, 0xFFFFFFFF, true);
            lineY += lineStep;
        }
        graphics.disableScissor();
    }

    private void rebuildPreview() {
        Component samplePrefix = Component.translatable("text.tips_reborn.periodic.prefix");
        Component sampleTitle = Component.translatable("gui.tips_reborn.chat_format.sample_title");
        Component sampleBody = Component.translatable("gui.tips_reborn.chat_format.sample_text");
        Component sampleCategory = Component.translatable("tips_reborn.category.combat");

        MutableComponent formatted = PeriodicMessageFormatter.format(
                this.currentFormat,
                samplePrefix,
                sampleTitle,
                sampleBody,
                sampleCategory
        );
        int innerWidth = Math.max(40, this.contentWidth - 16);
        this.previewLines = this.font.split(formatted, innerWidth);
    }

    private void insertToken(String token) {
        if (this.formatBox == null) {
            return;
        }
        this.formatBox.insertText(token);
        this.setFocused(this.formatBox);
        this.formatBox.setFocused(true);
    }

    private void resetToDefault() {
        if (this.formatBox == null) {
            return;
        }
        this.formatBox.setValue(TipsRebornConfig.DEFAULT_PERIODIC_CHAT_FORMAT);
        this.formatBox.moveCursorToEnd(false);
        this.setFocused(this.formatBox);
        this.formatBox.setFocused(true);
    }

    private void saveAndClose() {
        String raw = this.formatBox != null ? this.formatBox.getValue() : this.currentFormat;
        String trimmed = raw == null ? "" : raw.trim();
        TipsRebornConfig config = TipsRebornConfig.get();
        config.periodicChatFormat = trimmed.isBlank()
                ? TipsRebornConfig.DEFAULT_PERIODIC_CHAT_FORMAT
                : trimmed;
        config.normalize();
        TipsRebornConfig.save();
        this.onClose();
    }

    private static final class ColorCodeButton extends Button.Plain {
        private final int swatchColor;

        private ColorCodeButton(
                int x,
                int y,
                int width,
                int height,
                Component message,
                int swatchColor,
                OnPress onPress
        ) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
            this.swatchColor = swatchColor;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            super.extractContents(graphics, mouseX, mouseY, partialTick);
            if (this.width >= 8 && this.height >= 8) {
                graphics.fill(
                        this.getX() + 2,
                        this.getY() + this.height - 3,
                        this.getX() + this.width - 2,
                        this.getY() + this.height - 1,
                        this.swatchColor
                );
            }
        }
    }
}
