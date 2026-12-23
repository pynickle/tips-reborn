package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.api.CustomConditionEvaluator;
import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.model.DisplayConditionSet;
import com.euphony.tips_reborn.model.RuleGroup;
import com.euphony.tips_reborn.model.ScreenTarget;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DisplayConditionEvaluatorTest {

    private static class BaseContainerScreen {
    }

    private static class CustomChestScreen extends BaseContainerScreen {
    }

    private final DisplayConditionEvaluator evaluator = new DisplayConditionEvaluator();

    @Test
    void emptyConditionsMatchDefaultScreensAndPeriodicContextButNotOptInScreens() {
        ConditionContext defaultScreenCtx = ConditionContext.builder()
                .screenTarget(ScreenTarget.of(true, Set.of("minecraft:pause"), Set.of("PauseScreen")))
                .build();
        ConditionContext optInScreenCtx = ConditionContext.builder()
                .screenTarget(ScreenTarget.of(false, Set.of("minecraft:title"), Set.of("TitleScreen")))
                .build();
        ConditionContext periodicCtx = ConditionContext.builder()
                .inWorld(true)
                .build();

        assertTrue(evaluator.evaluate(DisplayConditionSet.EMPTY, defaultScreenCtx, Map.of()));
        assertFalse(evaluator.evaluate(DisplayConditionSet.EMPTY, optInScreenCtx, Map.of()));
        assertTrue(evaluator.evaluate(DisplayConditionSet.EMPTY, periodicCtx, Map.of()));
    }

    @Test
    void screensConditionMatchesDefaultGroupSemanticIdsClassNamesAndSuperclassHierarchy() {
        ScreenTarget chestTarget = ScreenTarget.fromClass(CustomChestScreen.class, false, Set.of("minecraft:container"));
        ConditionContext chestCtx = ConditionContext.builder().screenTarget(chestTarget).build();

        // Matches superclass simple name
        DisplayConditionSet bySuperclass = DisplayConditionSet.builder()
                .screens(RuleGroup.anyOf("BaseContainerScreen"))
                .build();
        assertTrue(evaluator.evaluate(bySuperclass, chestCtx, Map.of()));

        // Matches full class name case-insensitively
        DisplayConditionSet byFullName = DisplayConditionSet.builder()
                .screens(RuleGroup.anyOf(CustomChestScreen.class.getName().toUpperCase()))
                .build();
        assertTrue(evaluator.evaluate(byFullName, chestCtx, Map.of()));

        // Matches semantic ID
        DisplayConditionSet bySemantic = DisplayConditionSet.builder()
                .screens(RuleGroup.anyOf("minecraft:container"))
                .build();
        assertTrue(evaluator.evaluate(bySemantic, chestCtx, Map.of()));

        // none_of excludes specific subclass while allowing superclass
        DisplayConditionSet excluded = DisplayConditionSet.builder()
                .screens(new RuleGroup(Set.of("BaseContainerScreen"), Set.of(), Set.of("CustomChestScreen")))
                .build();
        assertFalse(evaluator.evaluate(excluded, chestCtx, Map.of()));

        // tips_reborn:default matches default screens only
        DisplayConditionSet defaultGroup = DisplayConditionSet.builder()
                .screens(RuleGroup.anyOf("tips_reborn:default"))
                .build();
        assertFalse(evaluator.evaluate(defaultGroup, chestCtx, Map.of()));

        ConditionContext pauseCtx = ConditionContext.builder()
                .screenTarget(ScreenTarget.of(true, Set.of("minecraft:pause"), Set.of("PauseScreen")))
                .build();
        assertTrue(evaluator.evaluate(defaultGroup, pauseCtx, Map.of()));
    }

    @Test
    void screensConditionWithOnlyNoneOfStillRequiresDefaultScreen() {
        DisplayConditionSet excludeDeathOnly = DisplayConditionSet.builder()
                .screens(RuleGroup.noneOf("minecraft:death"))
                .build();

        ConditionContext pauseCtx = ConditionContext.builder()
                .screenTarget(ScreenTarget.of(true, Set.of("minecraft:pause"), Set.of("PauseScreen")))
                .build();
        ConditionContext deathCtx = ConditionContext.builder()
                .screenTarget(ScreenTarget.of(true, Set.of("minecraft:death"), Set.of("DeathScreen")))
                .build();
        ConditionContext titleCtx = ConditionContext.builder()
                .screenTarget(ScreenTarget.of(false, Set.of("minecraft:title"), Set.of("TitleScreen")))
                .build();
        ConditionContext chatCtx = ConditionContext.builder()
                .screenTarget(ScreenTarget.of(false, Set.of("minecraft:chat"), Set.of("ChatScreen")))
                .build();
        ConditionContext nullScreenCtx = ConditionContext.builder()
                .inWorld(true)
                .build();

        assertTrue(evaluator.evaluate(excludeDeathOnly, pauseCtx, Map.of()));
        assertFalse(evaluator.evaluate(excludeDeathOnly, deathCtx, Map.of()));
        assertFalse(evaluator.evaluate(excludeDeathOnly, titleCtx, Map.of()));
        assertFalse(evaluator.evaluate(excludeDeathOnly, chatCtx, Map.of()));
        assertTrue(evaluator.evaluate(excludeDeathOnly, nullScreenCtx, Map.of()));
    }

    @Test
    void modLoadedEvaluatesAnyAllAndNoneRules() {
        ConditionContext ctx = ConditionContext.builder()
                .loadedModIds(Set.of("minecraft", "tips_reborn", "jei", "jade"))
                .build();

        DisplayConditionSet matching = DisplayConditionSet.builder()
                .modLoaded(new RuleGroup(Set.of("rei", "jei"), Set.of("jade", "tips_reborn"), Set.of("optifine")))
                .build();
        assertTrue(evaluator.evaluate(matching, ctx, Map.of()));

        DisplayConditionSet missingAll = DisplayConditionSet.builder()
                .modLoaded(RuleGroup.allOf("jei", "create"))
                .build();
        assertFalse(evaluator.evaluate(missingAll, ctx, Map.of()));

        DisplayConditionSet blockedNone = DisplayConditionSet.builder()
                .modLoaded(RuleGroup.noneOf("jade"))
                .build();
        assertFalse(evaluator.evaluate(blockedNone, ctx, Map.of()));
    }

    @Test
    void inWorldAndGameModeConditionsRespectWorldState() {
        ConditionContext notInWorld = ConditionContext.builder()
                .inWorld(false)
                .gameMode("survival")
                .build();
        ConditionContext survivalInWorld = ConditionContext.builder()
                .inWorld(true)
                .gameMode("survival")
                .build();

        DisplayConditionSet requireOutOfWorld = DisplayConditionSet.builder().inWorld(false).build();
        assertTrue(evaluator.evaluate(requireOutOfWorld, notInWorld, Map.of()));
        assertFalse(evaluator.evaluate(requireOutOfWorld, survivalInWorld, Map.of()));

        DisplayConditionSet survivalOnly = DisplayConditionSet.builder()
                .gameMode(RuleGroup.anyOf("survival"))
                .build();
        assertFalse(evaluator.evaluate(survivalOnly, notInWorld, Map.of()));
        assertTrue(evaluator.evaluate(survivalOnly, survivalInWorld, Map.of()));

        DisplayConditionSet nonCreative = DisplayConditionSet.builder()
                .gameMode(RuleGroup.noneOf("creative"))
                .build();
        assertTrue(evaluator.evaluate(nonCreative, survivalInWorld, Map.of()));
        assertFalse(evaluator.evaluate(nonCreative, notInWorld, Map.of()));
    }

    @Test
    void biomesAndDimensionsMatchExactIdNamespaceTagAndRegexSafely() {
        ConditionContext ctx = ConditionContext.builder()
                .inWorld(true)
                .biomeId("minecraft:dark_forest")
                .biomeTags(Set.of("minecraft:is_forest", "minecraft:is_overworld"))
                .dimensionId("minecraft:the_nether")
                .dimensionTypeId("modpack:custom_nether_type")
                .dimensionTags(Set.of("c:nether"))
                .build();

        // Exact ID
        assertTrue(evaluator.evaluate(
                DisplayConditionSet.builder().biomes(RuleGroup.anyOf("minecraft:dark_forest")).build(),
                ctx, Map.of()
        ));
        // Namespace only (no colon)
        assertTrue(evaluator.evaluate(
                DisplayConditionSet.builder().biomes(RuleGroup.anyOf("minecraft")).build(),
                ctx, Map.of()
        ));
        assertFalse(evaluator.evaluate(
                DisplayConditionSet.builder().biomes(RuleGroup.anyOf("biomesoplenty")).build(),
                ctx, Map.of()
        ));
        // #tag
        assertTrue(evaluator.evaluate(
                DisplayConditionSet.builder().biomes(RuleGroup.anyOf("#minecraft:is_forest")).build(),
                ctx, Map.of()
        ));
        assertTrue(evaluator.evaluate(
                DisplayConditionSet.builder().dimensions(RuleGroup.anyOf("#c:nether")).build(),
                ctx, Map.of()
        ));
        // ~regex strips tilde and matches ID
        assertTrue(evaluator.evaluate(
                DisplayConditionSet.builder().biomes(RuleGroup.anyOf("~^minecraft:.*_forest$")).build(),
                ctx, Map.of()
        ));
        assertTrue(evaluator.evaluate(
                DisplayConditionSet.builder().dimensions(RuleGroup.anyOf("~.*nether$")).build(),
                ctx, Map.of()
        ));
        // dimensionTypeId matching (exact ID, namespace, regex)
        assertTrue(evaluator.evaluate(
                DisplayConditionSet.builder().dimensions(RuleGroup.anyOf("modpack:custom_nether_type")).build(),
                ctx, Map.of()
        ));
        assertTrue(evaluator.evaluate(
                DisplayConditionSet.builder().dimensions(RuleGroup.anyOf("modpack")).build(),
                ctx, Map.of()
        ));
        assertTrue(evaluator.evaluate(
                DisplayConditionSet.builder().dimensions(RuleGroup.anyOf("~^modpack:.*_type$")).build(),
                ctx, Map.of()
        ));
        assertFalse(evaluator.evaluate(
                DisplayConditionSet.builder().dimensions(RuleGroup.noneOf("modpack:custom_nether_type")).build(),
                ctx, Map.of()
        ));
        // Invalid regex fails gracefully without throwing
        assertFalse(evaluator.evaluate(
                DisplayConditionSet.builder().biomes(RuleGroup.anyOf("~[unclosed")).build(),
                ctx, Map.of()
        ));
        // Requires inWorld
        ConditionContext menuCtx = ConditionContext.builder()
                .inWorld(false)
                .biomeId("minecraft:dark_forest")
                .build();
        assertFalse(evaluator.evaluate(
                DisplayConditionSet.builder().biomes(RuleGroup.anyOf("minecraft:dark_forest")).build(),
                menuCtx, Map.of()
        ));
    }

    @Test
    void advancementsEvaluateExactNamespaceAndRegexAcrossCompletedSet() {
        ConditionContext ctx = ConditionContext.builder()
                .inWorld(true)
                .completedAdvancements(Set.of(
                        "minecraft:story/root",
                        "minecraft:story/mine_stone",
                        "minecraft:nether/root"
                ))
                .build();

        DisplayConditionSet progressed = DisplayConditionSet.builder()
                .advancements(new RuleGroup(
                        Set.of("~^minecraft:story/mine_.*"),
                        Set.of("minecraft:story/root", "minecraft"),
                        Set.of("minecraft:end/kill_dragon")
                ))
                .build();
        assertTrue(evaluator.evaluate(progressed, ctx, Map.of()));

        DisplayConditionSet alreadyFinished = DisplayConditionSet.builder()
                .advancements(RuleGroup.noneOf("minecraft:nether/root"))
                .build();
        assertFalse(evaluator.evaluate(alreadyFinished, ctx, Map.of()));
    }

    @Test
    void customConditionsUseRegisteredEvaluatorsAndFailClosedWhenUnknown() {
        ConditionContext ctx = ConditionContext.builder().inWorld(true).build();
        DisplayConditionSet cond = DisplayConditionSet.builder()
                .customCondition("example:always_when_true", new JsonPrimitive(true))
                .build();

        CustomConditionEvaluator custom = (config, c) -> config.isJsonPrimitive() && config.getAsBoolean() && c.inWorld();

        assertTrue(evaluator.evaluate(cond, ctx, Map.of("example:always_when_true", custom)));
        assertFalse(evaluator.evaluate(cond, ctx, Map.of()));
        assertFalse(evaluator.evaluate(cond, ctx));
    }

    @Test
    void conditionContextReusesPreFrozenCleanSetsWithoutReallocating() {
        Set<String> frozenMods = ConditionContext.freezeClean(Set.of(" tips_reborn ", "jei", "   "));
        Set<String> frozenAdv = ConditionContext.freezeClean(Set.of("minecraft:story/root"));

        assertEquals(Set.of("tips_reborn", "jei"), frozenMods);
        assertThrows(UnsupportedOperationException.class, () -> frozenMods.add("other"));

        ConditionContext ctx = ConditionContext.builder()
                .loadedModIds(frozenMods)
                .completedAdvancements(frozenAdv)
                .build();

        assertSame(frozenMods, ctx.loadedModIds());
        assertSame(frozenAdv, ctx.completedAdvancements());
        assertTrue(ConditionContext.containsIgnoreCase(frozenMods, "TIPS_REBORN"));
        assertTrue(ConditionContext.containsIgnoreCase(frozenMods, "JEI"));
        assertFalse(ConditionContext.containsIgnoreCase(frozenMods, "create"));
    }
}
