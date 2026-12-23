package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.model.TipSourceDescriptor;
import com.euphony.tips_reborn.model.TipSourceType;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class TipCategoryParserTest {

    @Test
    void parsesSingleCategoryFileWithInferredAndExplicitId() {
        String singleJson = """
                {
                  "title": "Arcane Magic",
                  "color": "#A855F7"
                }
                """;
        TipCategoryParser.ParseResult inferred = TipCategoryParser.parse(
                singleJson,
                "mymod",
                TipId.of("mymod", "magic"),
                "mymod:magic.json"
        );
        assertFalse(inferred.hasErrors(), () -> "Unexpected errors: " + inferred.errors());
        assertEquals(1, inferred.categories().size());
        TipCategory magic = inferred.categories().get(0);
        assertEquals(TipId.of("mymod", "magic"), magic.id());
        assertEquals(new JsonPrimitive("Arcane Magic"), magic.titleJson());
        assertEquals(0xA855F7, magic.accentColor());

        String explicitJson = """
                {
                  "id": "custom_pack:bosses",
                  "title": { "translate": "custom_pack.category.bosses" },
                  "color": "0xFF6B6B"
                }
                """;
        TipCategoryParser.ParseResult explicit = TipCategoryParser.parse(
                explicitJson,
                "local",
                TipId.of("local", "ignored"),
                "local:bosses.json"
        );
        assertFalse(explicit.hasErrors());
        assertEquals(1, explicit.categories().size());
        assertEquals(TipId.of("custom_pack", "bosses"), explicit.categories().get(0).id());
        assertEquals(0xFF6B6B, explicit.categories().get(0).accentColor());
        assertTrue(explicit.categories().get(0).titleJson().isJsonObject());
    }

    @Test
    void parsesBundleArrayAndObjectMapFormatsWithAllColorRepresentations() {
        String bundleJson = """
                {
                  "categories": [
                    { "id": "qa_demo:qa_showcase", "title": "QA Showcase", "color": "#38BDF8" },
                    { "id": "qa_demo:bare_hex", "title": "Bare Hex", "color": "34D399" },
                    { "id": "qa_demo:int_color", "title": "Int Color", "color": 16753920 },
                    { "id": "qa_demo:auto_color", "title": "Auto Color" }
                  ]
                }
                """;
        TipCategoryParser.ParseResult bundle = TipCategoryParser.parse(bundleJson, "local", null, "categories.json");
        assertFalse(bundle.hasErrors(), () -> "Unexpected errors: " + bundle.errors());
        assertEquals(4, bundle.categories().size());
        assertEquals(0x38BDF8, bundle.categories().get(0).accentColor());
        assertEquals(0x34D399, bundle.categories().get(1).accentColor());
        assertEquals(0xFFA500, bundle.categories().get(2).accentColor());
        assertEquals(
                TipCategory.deterministicAccentColor(TipId.of("qa_demo", "auto_color")),
                bundle.categories().get(3).accentColor()
        );

        String mapJson = """
                {
                  "qa_demo:showcase": {
                    "title": "QA Showcase",
                    "color": "#38BDF8"
                  },
                  "qa_demo:mechanics_plus": {
                    "color": "0xF472B6"
                  }
                }
                """;
        TipCategoryParser.ParseResult map = TipCategoryParser.parse(mapJson, "local", null, "categories.json");
        assertFalse(map.hasErrors(), () -> "Unexpected errors: " + map.errors());
        assertEquals(2, map.categories().size());
        assertEquals(TipId.of("qa_demo", "showcase"), map.categories().get(0).id());
        assertEquals(0x38BDF8, map.categories().get(0).accentColor());
        assertNull(map.categories().get(1).titleJson());
        assertEquals(0xF472B6, map.categories().get(1).accentColor());
    }

    @Test
    void parsesBareKeyObjectMapUsingDefaultNamespaceEvenWhenDefaultIdPresent() {
        String bareMapJson = """
                {
                  "bosses": {
                    "title": "Boss Encounters",
                    "color": "#EF4444"
                  },
                  "loot": {
                    "color": "#22C55E"
                  }
                }
                """;
        TipCategoryParser.ParseResult result = TipCategoryParser.parse(
                bareMapJson,
                "mymod",
                TipId.of("mymod", "extra_categories"),
                "mymod:extra_categories.json"
        );
        assertFalse(result.hasErrors(), () -> "Unexpected errors: " + result.errors());
        assertEquals(2, result.categories().size());
        assertEquals(TipId.of("mymod", "bosses"), result.categories().get(0).id());
        assertEquals(0xEF4444, result.categories().get(0).accentColor());
        assertEquals(TipId.of("mymod", "loot"), result.categories().get(1).id());
        assertEquals(0x22C55E, result.categories().get(1).accentColor());
    }

    @Test
    void isolatesInvalidColorAndMalformedEntries() {
        String mixedJson = """
                {
                  "categories": [
                    { "id": "qa_demo:good", "title": "Good", "color": "#22C55E" },
                    { "id": "qa_demo:bad_color", "title": "Bad", "color": "#12345" },
                    { "title": "Missing ID", "color": "#FFFFFF" }
                  ]
                }
                """;
        TipCategoryParser.ParseResult result = TipCategoryParser.parse(mixedJson, "local", null, "mixed.json");
        assertEquals(1, result.categories().size());
        assertEquals(TipId.of("qa_demo", "good"), result.categories().get(0).id());
        assertEquals(2, result.errors().size());
    }

    @Test
    void humanizesCategoryIdsAndProducesDeterministicReadableColors() {
        assertEquals("Getting Started", TipCategory.humanizeId(TipId.of("qa_demo", "getting_started")));
        assertEquals("Boss Tips", TipCategory.humanizeId(TipId.of("qa_demo", "combat/boss_tips")));
        assertEquals("Redstone Clock", TipCategory.humanizeId(TipId.of("local", "redstone-clock")));

        TipId customId = TipId.of("qa_demo", "unregistered_cat");
        int c1 = TipCategory.deterministicAccentColor(customId);
        int c2 = TipCategory.deterministicAccentColor(customId);
        assertEquals(c1, c2);
        assertTrue(c1 > 0 && c1 <= 0xFFFFFF);
    }

    @Test
    void derivesLocalCategoryIdsFromRootAndSubfolders() {
        Path root = Path.of("config/tips_reborn/categories");
        assertEquals(
                Optional.of(TipId.of("local", "magic")),
                TipCategoryParser.deriveLocalCategoryId(root, root.resolve("magic.json"))
        );
        assertEquals(
                Optional.of(TipId.of("qa_demo", "showcase")),
                TipCategoryParser.deriveLocalCategoryId(root, root.resolve("qa_demo/showcase.json"))
        );
    }

    @Test
    void registryMergesBuiltInsApiAndLoadedCategoriesCleanly() {
        TipId customId = TipId.of("test_ns", "custom_cat");
        TipCategory apiCat = TipCategory.of(customId, "API Title", 0x112233);
        TipCategory loadedOverride = TipCategory.of(customId, "Loaded Title", 0x445566);

        TipCategoryRegistry.INSTANCE.registerApiCategory(apiCat);
        assertEquals(0x112233, TipCategoryRegistry.INSTANCE.resolve(customId).accentColor());

        TipCategoryRegistry.INSTANCE.replaceLoadedCategories(List.of(loadedOverride));
        assertEquals(0x445566, TipCategoryRegistry.INSTANCE.resolve(customId).accentColor());

        // Clearing loaded categories restores API category without wiping built-ins
        TipCategoryRegistry.INSTANCE.replaceLoadedCategories(List.of());
        assertEquals(0x112233, TipCategoryRegistry.INSTANCE.resolve(customId).accentColor());
        assertEquals(TipCategory.COMBAT, TipCategoryRegistry.INSTANCE.resolve(TipCategory.COMBAT.id()));
    }

    @Test
    void sourceDescriptorHidesBuiltInNamespaceAndFormatsHierarchy() {
        TipSourceDescriptor builtIn = new TipSourceDescriptor("tips_reborn", TipSourceType.BUILT_IN);
        assertEquals("gui.tips_reborn.source.built_in", builtIn.parentTranslationKey());
        assertFalse(builtIn.hasSubLabel());
        assertNull(builtIn.subLabel());

        TipSourceDescriptor localRoot = new TipSourceDescriptor("local", TipSourceType.LOCAL_FILE);
        assertEquals("gui.tips_reborn.source.local", localRoot.parentTranslationKey());
        assertFalse(localRoot.hasSubLabel());

        TipSourceDescriptor localSub = new TipSourceDescriptor("qa_demo", TipSourceType.LOCAL_FILE);
        assertEquals("gui.tips_reborn.source.local", localSub.parentTranslationKey());
        assertTrue(localSub.hasSubLabel());
        assertEquals("qa_demo", localSub.subLabel());

        TipSourceDescriptor pack = new TipSourceDescriptor("tips_reborn_demo", TipSourceType.RESOURCE_PACK);
        assertEquals("gui.tips_reborn.source.pack", pack.parentTranslationKey());
        assertTrue(pack.hasSubLabel());
        assertEquals("tips_reborn_demo", pack.subLabel());

        assertTrue(builtIn.compareTo(localRoot) < 0);
        assertTrue(localRoot.compareTo(localSub) < 0);
        assertTrue(localSub.compareTo(pack) < 0);
    }
}
