package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.model.DisplayConditionSet;
import com.euphony.tips_reborn.model.RuleGroup;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.model.TipSourceType;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TipParserTest {

    @Test
    void parsesMinimalSingleTipFile() {
        String json = """
                {
                  "text": { "translate": "tip.tips_reborn.general.welcome" }
                }
                """;

        TipParser.ParseResult result = TipParser.parse(
                json, "tips_reborn", "general/welcome", TipSourceType.BUILT_IN, "assets/tips_reborn/tips_reborn/general/welcome.json"
        );

        assertFalse(result.hasErrors());
        assertEquals(1, result.tips().size());
        TipDefinition tip = result.tips().get(0);
        assertEquals(TipId.of("tips_reborn", "general/welcome"), tip.id());
        assertEquals("tip.tips_reborn.general.welcome", tip.textJson().getAsJsonObject().get("translate").getAsString());
        assertNull(tip.titleJson());
        assertNull(tip.category());
        assertEquals(1, tip.weight());
        assertNull(tip.cycleTimeMs());
        assertTrue(tip.conditions().isEmpty());
        assertEquals(TipSourceType.BUILT_IN, tip.sourceType());
    }

    @Test
    void parsesFullSingleTipWithConditionsAndCustomCondition() {
        String json = """
                {
                  "text": ["Press ", { "keybind": "key.jump" }, " to jump."],
                  "title": { "translate": "tips_reborn.title.custom" },
                  "category": "tips_reborn:controls",
                  "weight": 4,
                  "cycle_time": 8500,
                  "conditions": {
                    "screens": { "any_of": ["tips_reborn:default", "minecraft:pause"], "none_of": ["minecraft:death"] },
                    "mod_loaded": { "all_of": ["jei", "jade"] },
                    "biomes": { "any_of": ["#minecraft:is_forest", "~^minecraft:.*_taiga$"] },
                    "dimensions": { "any_of": ["minecraft:overworld"] },
                    "advancements": { "none_of": ["minecraft:story/mine_diamond"] },
                    "game_mode": { "any_of": ["survival", "adventure"] },
                    "in_world": true,
                    "example:weather": "rain"
                  }
                }
                """;

        TipParser.ParseResult result = TipParser.parse(
                json, "tips_reborn", "controls/jump", TipSourceType.RESOURCE_PACK, "pack:controls/jump.json"
        );

        assertFalse(result.hasErrors(), () -> "Unexpected errors: " + result.errors());
        assertEquals(1, result.tips().size());
        TipDefinition tip = result.tips().get(0);
        assertEquals(TipId.of("tips_reborn", "controls/jump"), tip.id());
        assertTrue(tip.textJson().isJsonArray());
        assertNotNull(tip.titleJson());
        assertEquals(TipId.of("tips_reborn", "controls"), tip.category());
        assertEquals(4, tip.weight());
        assertEquals(8500, tip.cycleTimeMs());

        DisplayConditionSet cond = tip.conditions();
        assertEquals(new RuleGroup(Set.of("tips_reborn:default", "minecraft:pause"), Set.of(), Set.of("minecraft:death")), cond.screens());
        assertEquals(RuleGroup.allOf("jei", "jade"), cond.modLoaded());
        assertEquals(RuleGroup.anyOf("#minecraft:is_forest", "~^minecraft:.*_taiga$"), cond.biomes());
        assertEquals(RuleGroup.anyOf("minecraft:overworld"), cond.dimensions());
        assertEquals(RuleGroup.noneOf("minecraft:story/mine_diamond"), cond.advancements());
        assertEquals(RuleGroup.anyOf("survival", "adventure"), cond.gameMode());
        assertEquals(Boolean.TRUE, cond.inWorld());
        assertEquals("rain", cond.customConditions().get("example:weather").getAsString());
    }

    @Test
    void parsesTipBundleWithDefaultsInheritanceAndFieldOverrides() {
        String json = """
                {
                  "defaults": {
                    "title": { "translate": "tips_reborn.category.combat" },
                    "category": "tips_reborn:combat",
                    "weight": 2,
                    "cycle_time": 6000,
                    "conditions": {
                      "mod_loaded": { "all_of": ["combat_mod"] },
                      "in_world": true
                    }
                  },
                  "tips": [
                    {
                      "id": "combat/shield_block",
                      "text": "Raise your shield to block arrows."
                    },
                    {
                      "text": "Axes can disable shields temporarily.",
                      "weight": 5,
                      "cycle_time": 9000,
                      "conditions": {
                        "biomes": { "any_of": ["minecraft:plains"] }
                      }
                    },
                    {
                      "id": "combat/general_note",
                      "text": "Custom title cleared.",
                      "title": null,
                      "conditions": {
                        "in_world": false
                      }
                    }
                  ]
                }
                """;

        TipParser.ParseResult result = TipParser.parse(
                json, "mypack", "combat_bundle", TipSourceType.LOCAL_FILE, "tips/mypack/combat_bundle.json"
        );

        assertFalse(result.hasErrors(), () -> "Unexpected errors: " + result.errors());
        assertEquals(3, result.tips().size());

        TipDefinition first = result.tips().get(0);
        assertEquals(TipId.of("mypack", "combat/shield_block"), first.id());
        assertNotNull(first.titleJson());
        assertEquals(TipId.of("tips_reborn", "combat"), first.category());
        assertEquals(2, first.weight());
        assertEquals(6000, first.cycleTimeMs());
        assertEquals(RuleGroup.allOf("combat_mod"), first.conditions().modLoaded());
        assertEquals(Boolean.TRUE, first.conditions().inWorld());

        TipDefinition second = result.tips().get(1);
        assertEquals(TipId.of("mypack", "combat_bundle#1"), second.id());
        assertEquals(5, second.weight());
        assertEquals(9000, second.cycleTimeMs());
        // Inherited mod_loaded + in_world AND added biomes
        assertEquals(RuleGroup.allOf("combat_mod"), second.conditions().modLoaded());
        assertEquals(Boolean.TRUE, second.conditions().inWorld());
        assertEquals(RuleGroup.anyOf("minecraft:plains"), second.conditions().biomes());

        TipDefinition third = result.tips().get(2);
        assertEquals(TipId.of("mypack", "combat/general_note"), third.id());
        assertNull(third.titleJson());
        assertEquals(Boolean.FALSE, third.conditions().inWorld());
        assertEquals(RuleGroup.allOf("combat_mod"), third.conditions().modLoaded());
    }

    @Test
    void isolatesMalformedEntriesInsideBundleWithoutDroppingValidTips() {
        String json = """
                {
                  "tips": [
                    { "id": "ok_one", "text": "Valid tip 1" },
                    { "id": "missing_text" },
                    { "id": "bad_weight", "text": "Bad weight", "weight": 0 },
                    { "id": "bad_cycle", "text": "Bad cycle", "cycle_time": -100 },
                    { "id": "ok_two", "text": "Valid tip 2" }
                  ]
                }
                """;

        TipParser.ParseResult result = TipParser.parse(
                json, "local", "mixed", TipSourceType.LOCAL_FILE, "tips/mixed.json"
        );

        assertEquals(2, result.tips().size());
        assertEquals(TipId.of("local", "ok_one"), result.tips().get(0).id());
        assertEquals(TipId.of("local", "ok_two"), result.tips().get(1).id());
        assertEquals(3, result.errors().size());
    }

    @Test
    void rejectsInvalidJsonAndLegacyTipsmodFormatCleanly() {
        TipParser.ParseResult syntaxErr = TipParser.parse(
                "{ broken json", "local", "broken", TipSourceType.LOCAL_FILE, "tips/broken.json"
        );
        assertTrue(syntaxErr.tips().isEmpty());
        assertTrue(syntaxErr.hasErrors());

        String legacyTipsmod = """
                {
                  "type": "tipsmod:simple",
                  "title": { "text": "Old Tip" },
                  "tip": { "text": "Legacy format is unsupported." }
                }
                """;
        TipParser.ParseResult legacyErr = TipParser.parse(
                legacyTipsmod, "tipsmod", "old", TipSourceType.RESOURCE_PACK, "assets/tipsmod/tips/old.json"
        );
        assertTrue(legacyErr.tips().isEmpty());
        assertTrue(legacyErr.hasErrors());
    }

    @Test
    void derivesLocalNamespaceAndPathPerSpec() {
        Path root = Path.of("config", "tips_reborn", "tips");

        Optional<TipParser.LocalTipLocation> rootFile = TipParser.deriveLocalNamespaceAndPath(
                root, root.resolve("foo.json")
        );
        assertEquals(Optional.of(new TipParser.LocalTipLocation("local", "foo")), rootFile);

        Optional<TipParser.LocalTipLocation> nested = TipParser.deriveLocalNamespaceAndPath(
                root, root.resolve("mypack").resolve("combat").resolve("bar.json")
        );
        assertEquals(Optional.of(new TipParser.LocalTipLocation("mypack", "combat/bar")), nested);

        Optional<TipParser.LocalTipLocation> invalidName = TipParser.deriveLocalNamespaceAndPath(
                root, root.resolve("Bad Namespace").resolve("bar.json")
        );
        assertTrue(invalidName.isEmpty());
    }
}
