package com.euphony.tips_reborn;

import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.model.TipSourceType;
import com.euphony.tips_reborn.service.TipParser;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuiltInResourcesValidationTest {
    private static final List<String> SUPPORTED_LOCALES = List.of(
            "en_us", "zh_cn", "zh_tw", "ja_jp", "ko_kr",
            "ru_ru", "es_es", "de_de", "fr_fr", "pt_br"
    );

    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("%(?:\\d+\\$)?[a-zA-Z]");

    @Test
    void builtInTipsParseCleanlyWithAtLeast48UniqueTips() throws IOException {
        Path assetsRoot = resolveAssetsRoot();
        Path tipsDir = assetsRoot.resolve("tips_reborn");
        assertTrue(Files.isDirectory(tipsDir), "Built-in tips directory must exist: " + tipsDir);

        List<Path> jsonFiles;
        try (Stream<Path> walk = Files.walk(tipsDir)) {
            jsonFiles = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .toList();
        }
        assertFalse(jsonFiles.isEmpty(), "Expected built-in tip JSON files");

        Set<TipId> seenIds = new LinkedHashSet<>();
        List<TipDefinition> allTips = new ArrayList<>();
        for (Path file : jsonFiles) {
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            String rel = tipsDir.relativize(file).toString().replace('\\', '/');
            String pathNoExt = rel.substring(0, rel.length() - 5);

            TipParser.ParseResult result = TipParser.parse(
                    raw,
                    TipsReborn.MOD_ID,
                    pathNoExt,
                    TipSourceType.BUILT_IN,
                    rel
            );
            assertTrue(result.errors().isEmpty(), "Parse errors in " + rel + ": " + result.errors());
            assertFalse(result.tips().isEmpty(), "Expected tips in " + rel);

            for (TipDefinition tip : result.tips()) {
                assertTrue(seenIds.add(tip.id()), "Duplicate built-in tip ID: " + tip.id());
                allTips.add(tip);
            }
        }

        assertTrue(allTips.size() >= 48, "Expected at least 48 built-in tips, found " + allTips.size());

        Map<String, String> enUs = loadLangFile(assetsRoot.resolve("lang").resolve("en_us.json"));
        for (TipDefinition tip : allTips) {
            Set<String> keys = new LinkedHashSet<>();
            collectTranslateKeys(tip.textJson(), keys);
            if (tip.titleJson() != null) {
                collectTranslateKeys(tip.titleJson(), keys);
            }
            for (String key : keys) {
                assertTrue(enUs.containsKey(key), "Missing translation key '" + key + "' in en_us.json for tip " + tip.id());
            }
        }

        for (TipCategory category : TipCategory.builtIns()) {
            assertTrue(
                    enUs.containsKey(category.translationKey()),
                    "Missing category translation key in en_us.json: " + category.translationKey()
            );
        }
    }

    @Test
    void allTenLocalesHaveFullKeyParityAndMatchingPlaceholders() throws IOException {
        Path langDir = resolveAssetsRoot().resolve("lang");
        assertTrue(Files.isDirectory(langDir), "Lang directory must exist: " + langDir);

        Map<String, String> enUs = loadLangFile(langDir.resolve("en_us.json"));
        assertFalse(enUs.isEmpty(), "en_us.json must not be empty");

        for (String locale : SUPPORTED_LOCALES) {
            Path file = langDir.resolve(locale + ".json");
            assertTrue(Files.isRegularFile(file), "Missing locale file: " + file);

            Map<String, String> localeMap = loadLangFile(file);

            Set<String> missing = new LinkedHashSet<>(enUs.keySet());
            missing.removeAll(localeMap.keySet());
            assertTrue(missing.isEmpty(), locale + ".json is missing keys: " + missing);

            Set<String> extra = new LinkedHashSet<>(localeMap.keySet());
            extra.removeAll(enUs.keySet());
            assertTrue(extra.isEmpty(), locale + ".json has extra keys not in en_us.json: " + extra);

            for (Map.Entry<String, String> entry : enUs.entrySet()) {
                String key = entry.getKey();
                String enValue = entry.getValue();
                String localized = localeMap.get(key);
                assertFalse(localized.isBlank(), locale + ".json has blank translation for key: " + key);
                assertEquals(
                        countPlaceholders(enValue),
                        countPlaceholders(localized),
                        "Placeholder count mismatch in " + locale + ".json for key '" + key + "'"
                );
            }
        }
    }

    private static Path resolveAssetsRoot() {
        Path direct = Path.of("src/main/resources/assets/tips_reborn");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        return Path.of("common/src/main/resources/assets/tips_reborn");
    }

    private static Map<String, String> loadLangFile(Path file) throws IOException {
        String raw = Files.readString(file, StandardCharsets.UTF_8);
        JsonElement element = JsonParser.parseString(raw);
        assertTrue(element != null && element.isJsonObject(), "Lang file must be a JSON object: " + file);

        JsonObject obj = element.getAsJsonObject();
        Map<String, String> map = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            JsonElement val = entry.getValue();
            assertTrue(
                    val != null && val.isJsonPrimitive() && val.getAsJsonPrimitive().isString(),
                    "Non-string value in " + file + " for key " + entry.getKey()
            );
            map.put(entry.getKey(), val.getAsString());
        }
        return map;
    }

    private static void collectTranslateKeys(JsonElement element, Set<String> out) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonObject()) {
            JsonObject obj = element.getAsJsonObject();
            if (obj.has("translate") && obj.get("translate").isJsonPrimitive()) {
                out.add(obj.get("translate").getAsString());
            }
            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                collectTranslateKeys(entry.getValue(), out);
            }
        } else if (element.isJsonArray()) {
            for (JsonElement item : element.getAsJsonArray()) {
                collectTranslateKeys(item, out);
            }
        }
    }

    private static int countPlaceholders(String text) {
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }
}
