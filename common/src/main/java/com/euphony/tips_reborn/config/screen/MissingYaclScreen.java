package com.euphony.tips_reborn.config.screen;

import com.euphony.tips_reborn.client.screen.TipBrowserScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.net.URI;
import java.util.List;

/**
 * Vanilla fallback screen shown when opening settings without YetAnotherConfigLib installed.
 */
public final class MissingYaclScreen extends Screen {
    private static final URI YACL_URI = URI.create("https://modrinth.com/mod/yacl");

    private final Screen parent;
    private List<FormattedCharSequence> bodyLines = List.of();

    public MissingYaclScreen(Screen parent) {
        super(Component.translatable("gui.tips_reborn.missing_yacl.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int maxTextWidth = Math.min(340, this.width - 40);
        this.bodyLines = this.font.split(Component.translatable("gui.tips_reborn.missing_yacl.body"), maxTextWidth);

        int centerX = this.width / 2;
        int buttonWidth = 200;
        int startY = Math.max(this.height / 2 + 12, 76 + this.bodyLines.size() * (this.font.lineHeight + 2));

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.tips_reborn.missing_yacl.open_browser"),
                        btn -> this.minecraft.gui.setScreen(new TipBrowserScreen(this.parent))
                )
                .bounds(centerX - buttonWidth / 2, startY, buttonWidth, 20)
                .build());

        this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.tips_reborn.missing_yacl.download_yacl"),
                        btn -> ConfirmLinkScreen.confirmLinkNow(this, YACL_URI)
                )
                .bounds(centerX - buttonWidth / 2, startY + 26, buttonWidth, 20)
                .build());

        this.addRenderableWidget(Button.builder(
                        CommonComponents.GUI_BACK,
                        btn -> this.onClose()
                )
                .bounds(centerX - buttonWidth / 2, startY + 52, buttonWidth, 20)
                .build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        int centerX = this.width / 2;
        int titleY = Math.max(36, this.height / 2 - 58);
        graphics.centeredText(this.font, this.title, centerX, titleY, 0xFFFFFFFF);

        int lineY = titleY + 20;
        for (FormattedCharSequence line : this.bodyLines) {
            graphics.centeredText(this.font, line, centerX, lineY, 0xFFCCCCCC);
            lineY += this.font.lineHeight + 2;
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }
}
