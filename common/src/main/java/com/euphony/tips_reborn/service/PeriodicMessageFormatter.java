package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.config.TipsRebornConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * Formats periodic in-game chat messages from a user-configurable template supporting
 * Minecraft {@code &} color/formatting codes ({@code &0}-{@code &9}, {@code &a}-{@code &f},
 * {@code &k}-{@code &o}, {@code &r}, {@code &&} literal ampersand) and component placeholders
 * ({@code %prefix%}, {@code %title%}, {@code %text%}, {@code %category%}) while preserving
 * rich component styling, keybinds, and {@link net.minecraft.network.chat.ClickEvent}s.
 */
public final class PeriodicMessageFormatter {
    private static final String TOKEN_PREFIX = "%prefix%";
    private static final String TOKEN_TITLE = "%title%";
    private static final String TOKEN_TEXT = "%text%";
    private static final String TOKEN_CATEGORY = "%category%";

    private PeriodicMessageFormatter() {
    }

    public static MutableComponent format(
            String template,
            Component prefix,
            Component title,
            Component text,
            Component category
    ) {
        String effective = (template == null || template.isBlank())
                ? TipsRebornConfig.DEFAULT_PERIODIC_CHAT_FORMAT
                : template;

        MutableComponent root = Component.empty();
        Style currentStyle = Style.EMPTY;
        StringBuilder literalBuf = new StringBuilder();

        int len = effective.length();
        int i = 0;
        while (i < len) {
            char c = effective.charAt(i);
            if (c == '&' && i + 1 < len) {
                char next = effective.charAt(i + 1);
                if (next == '&') {
                    literalBuf.append('&');
                    i += 2;
                    continue;
                }
                ChatFormatting fmt = ChatFormatting.getByCode(Character.toLowerCase(next));
                if (fmt != null) {
                    flushLiteral(root, literalBuf, currentStyle);
                    currentStyle = applyFormatting(currentStyle, fmt);
                    i += 2;
                    continue;
                }
            } else if (c == '%') {
                String matchedToken = matchToken(effective, i);
                if (matchedToken != null) {
                    flushLiteral(root, literalBuf, currentStyle);
                    Component replacement = switch (matchedToken) {
                        case TOKEN_PREFIX -> prefix;
                        case TOKEN_TITLE -> title;
                        case TOKEN_TEXT -> text;
                        case TOKEN_CATEGORY -> category;
                        default -> null;
                    };
                    appendPlaceholder(root, replacement, currentStyle);
                    i += matchedToken.length();
                    continue;
                }
            }
            literalBuf.append(c);
            i++;
        }

        flushLiteral(root, literalBuf, currentStyle);
        return root;
    }

    private static String matchToken(String text, int offset) {
        if (text.startsWith(TOKEN_PREFIX, offset)) {
            return TOKEN_PREFIX;
        }
        if (text.startsWith(TOKEN_TITLE, offset)) {
            return TOKEN_TITLE;
        }
        if (text.startsWith(TOKEN_TEXT, offset)) {
            return TOKEN_TEXT;
        }
        if (text.startsWith(TOKEN_CATEGORY, offset)) {
            return TOKEN_CATEGORY;
        }
        return null;
    }

    private static void flushLiteral(MutableComponent root, StringBuilder buffer, Style style) {
        if (buffer.isEmpty()) {
            return;
        }
        MutableComponent literal = Component.literal(buffer.toString());
        if (!style.isEmpty()) {
            literal.setStyle(style);
        }
        root.append(literal);
        buffer.setLength(0);
    }

    private static void appendPlaceholder(MutableComponent root, Component replacement, Style currentStyle) {
        if (replacement == null) {
            return;
        }
        MutableComponent copied = replacement.copy();
        if (currentStyle.isEmpty()) {
            root.append(copied);
        } else {
            root.append(Component.empty().setStyle(currentStyle).append(copied));
        }
    }

    private static Style applyFormatting(Style current, ChatFormatting fmt) {
        return switch (fmt) {
            case RESET -> Style.EMPTY;
            case OBFUSCATED -> current.withObfuscated(true);
            case BOLD -> current.withBold(true);
            case STRIKETHROUGH -> current.withStrikethrough(true);
            case UNDERLINE -> current.withUnderlined(true);
            case ITALIC -> current.withItalic(true);
            default -> Style.EMPTY.withColor(fmt);
        };
    }
}
