package com.euphony.tips_reborn.service;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PeriodicMessageFormatterTest {

    @Test
    void formatsColorCodesBoldResetAndDefaultPlaceholders() {
        Component prefix = Component.literal("[Tip]");
        Component title = Component.literal("Combat");
        Component body = Component.literal("Hold your shield up.");
        Component category = Component.literal("Combat");

        MutableComponent formatted = PeriodicMessageFormatter.format(
                "&6&l[%title%]&r %text%",
                prefix,
                title,
                body,
                category
        );

        assertEquals("[Combat] Hold your shield up.", formatted.getString());

        List<Component> leaves = collectLeaves(formatted);
        assertFalse(leaves.isEmpty());

        // "[" should be gold + bold
        Component openBracket = findLeaf(leaves, "[");
        assertNotNull(openBracket);
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GOLD), openBracket.getStyle().getColor());
        assertTrue(openBracket.getStyle().isBold());

        // Body after &r must NOT inherit gold or bold
        Component bodyLeaf = findLeaf(leaves, "Hold your shield up.");
        assertNotNull(bodyLeaf);
        assertNull(bodyLeaf.getStyle().getColor());
        assertFalse(bodyLeaf.getStyle().isBold());
    }

    @Test
    void escapesDoubleAmpersandAndKeepsUnknownCodesLiteral() {
        MutableComponent formatted = PeriodicMessageFormatter.format(
                "A && B &&a &&&aGreen &zKeep &",
                Component.empty(),
                Component.empty(),
                Component.empty(),
                Component.empty()
        );

        assertEquals("A & B &a &Green &zKeep &", formatted.getString());

        List<Component> leaves = collectLeaves(formatted);
        Component greenLeaf = findLeaf(leaves, "Green &zKeep &");
        assertNotNull(greenLeaf);
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GREEN), greenLeaf.getStyle().getColor());
    }

    @Test
    void substitutesAllFourPlaceholdersAndFallsBackWhenTemplateBlank() {
        Component prefix = Component.literal("[Tip]");
        Component title = Component.literal("Mace Smash");
        Component body = Component.literal("Fall before striking.");
        Component category = Component.literal("Combat");

        MutableComponent allFour = PeriodicMessageFormatter.format(
                "&e%prefix% &b(%category%) &a%title%&r: %text%",
                prefix,
                title,
                body,
                category
        );
        assertEquals("[Tip] (Combat) Mace Smash: Fall before striking.", allFour.getString());

        MutableComponent fallback = PeriodicMessageFormatter.format("   ", prefix, title, body, category);
        assertEquals("[Mace Smash] Fall before striking.", fallback.getString());
    }

    @Test
    void preservesRichStylingAndClickEventsInsideTextPlaceholder() {
        ClickEvent clickEvent = new ClickEvent.OpenUrl(URI.create("https://github.com/pynickle/tips-reborn"));
        MutableComponent body = Component.literal("Click ")
                .append(Component.literal("GitHub").withStyle(style -> style
                        .withColor(ChatFormatting.AQUA)
                        .withUnderlined(true)
                        .withClickEvent(clickEvent)))
                .append(Component.literal(" to open."));

        MutableComponent formatted = PeriodicMessageFormatter.format(
                "&6&l[%title%]&r %text%",
                Component.literal("[Tip]"),
                Component.literal("Quick Link"),
                body,
                Component.literal("Controls")
        );

        assertEquals("[Quick Link] Click GitHub to open.", formatted.getString());

        List<Component> leaves = collectLeaves(formatted);
        Component linkLeaf = findLeaf(leaves, "GitHub");
        assertNotNull(linkLeaf, "Expected 'GitHub' component leaf");
        assertEquals(clickEvent, linkLeaf.getStyle().getClickEvent());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.AQUA), linkLeaf.getStyle().getColor());
        assertTrue(linkLeaf.getStyle().isUnderlined());
    }

    @Test
    void colorCodeResetsPreviousFormattingFlagsLikeLegacyMinecraft() {
        MutableComponent formatted = PeriodicMessageFormatter.format(
                "&6&lBoldGold&bPlainAqua&oItalicAqua",
                Component.empty(),
                Component.empty(),
                Component.empty(),
                Component.empty()
        );

        List<Component> leaves = collectLeaves(formatted);
        Component boldGold = findLeaf(leaves, "BoldGold");
        Component plainAqua = findLeaf(leaves, "PlainAqua");
        Component italicAqua = findLeaf(leaves, "ItalicAqua");

        assertNotNull(boldGold);
        assertTrue(boldGold.getStyle().isBold());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GOLD), boldGold.getStyle().getColor());

        assertNotNull(plainAqua);
        assertFalse(plainAqua.getStyle().isBold());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.AQUA), plainAqua.getStyle().getColor());

        assertNotNull(italicAqua);
        assertTrue(italicAqua.getStyle().isItalic());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.AQUA), italicAqua.getStyle().getColor());
    }

    private static List<Component> collectLeaves(Component root) {
        List<Component> out = new ArrayList<>();
        collectLeavesRec(root, Style.EMPTY, out);
        return out;
    }

    private static void collectLeavesRec(Component component, Style parentStyle, List<Component> out) {
        Style effective = component.getStyle().applyTo(parentStyle);
        String ownText = component.getContents().visitUnbounded(java.util.Optional::of).orElse("");
        if (!ownText.isEmpty()) {
            out.add(Component.literal(ownText).setStyle(effective));
        }
        for (Component sibling : component.getSiblings()) {
            collectLeavesRec(sibling, effective, out);
        }
    }

    private static Component findLeaf(List<Component> leaves, String text) {
        for (Component leaf : leaves) {
            if (text.equals(leaf.getString())) {
                return leaf;
            }
        }
        return null;
    }
}
