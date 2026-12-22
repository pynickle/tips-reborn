package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.api.CustomConditionEvaluator;
import com.euphony.tips_reborn.api.TipsRebornAPI;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.model.ScreenTarget;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.model.TipSourceType;
import com.euphony.tips_reborn.platform.Platform;
import com.euphony.tips_reborn.service.DisplayConditionEvaluator;
import com.euphony.tips_reborn.service.TipParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Loads, merges, caches, and evaluates all {@link TipDefinition}s from Resource Packs
 * and the local tips directory.
 */
public final class TipManager {
    public static final TipManager INSTANCE = new TipManager();
    private static final String RESOURCE_PREFIX = "tips_reborn/";

    private final DisplayConditionEvaluator evaluator = new DisplayConditionEvaluator();
    private volatile List<TipDefinition> allTips = List.of();

    private TipManager() {
    }

    public DisplayConditionEvaluator getEvaluator() {
        return evaluator;
    }

    public List<TipDefinition> getAllTips() {
        return allTips;
    }

    public void reload(ResourceManager resourceManager) {
        Map<TipId, TipDefinition> merged = new LinkedHashMap<>();

        if (resourceManager != null) {
            loadFromResourceManager(resourceManager, merged);
        }
        loadFromLocalDirectory(TipsRebornConfig.getLocalTipsDir(), merged);

        List<TipDefinition> loaded = List.copyOf(merged.values());
        this.allTips = loaded;

        TipComponentResolver.clearCache();
        TipRenderer.INSTANCE.onReload();
        PeriodicTipService.INSTANCE.reset();
        TipsRebornAPI.notifyReload(loaded);

        TipsReborn.LOGGER.info("Loaded {} tips across {} sources", loaded.size(), countNamespaces(loaded));
    }

    public int reloadFromClient() {
        Minecraft mc = Minecraft.getInstance();
        ResourceManager manager = mc != null ? mc.getResourceManager() : null;
        reload(manager);
        return allTips.size();
    }

    public ConditionContext buildContext(Minecraft mc, Screen screen) {
        TipsRebornConfig config = TipsRebornConfig.get();
        ScreenTarget screenTarget = screen != null
                ? VanillaScreenRegistry.buildScreenTarget(screen, config, evaluator)
                : null;

        ConditionContext.Builder builder = ConditionContext.builder()
                .screenTarget(screenTarget)
                .loadedModIds(Platform.getModIds());

        if (mc != null && mc.level != null && mc.player != null) {
            builder.inWorld(true);

            if (mc.gameMode != null) {
                GameType mode = mc.gameMode.getPlayerMode();
                if (mode != null) {
                    builder.gameMode(mode.getName());
                }
            }

            Holder<Biome> biomeHolder = mc.level.getBiome(mc.player.blockPosition());
            biomeHolder.unwrapKey().ifPresent(key -> builder.biomeId(key.location().toString()));
            List<String> biomeTagList = biomeHolder.tags()
                    .map(tag -> tag.location().toString())
                    .toList();
            if (!biomeTagList.isEmpty()) {
                builder.biomeTags(biomeTagList);
            }

            builder.dimensionId(mc.level.dimension().location().toString());
            Holder<DimensionType> dimTypeHolder = mc.level.dimensionTypeRegistration();
            dimTypeHolder.unwrapKey().ifPresent(key -> builder.dimensionTypeId(key.location().toString()));
            List<String> dimTagList = dimTypeHolder.tags()
                    .map(tag -> tag.location().toString())
                    .toList();
            if (!dimTagList.isEmpty()) {
                builder.dimensionTags(dimTagList);
            }

            builder.completedAdvancements(AdvancementCache.getCompleted());
        } else {
            builder.inWorld(false);
        }

        return builder.build();
    }

    public List<TipDefinition> getEligibleTips(ConditionContext context, TipsRebornConfig config) {
        TipsRebornConfig cfg = config == null ? TipsRebornConfig.defaultSnapshot() : config;
        List<TipDefinition> current = this.allTips;
        if (current.isEmpty()) {
            return List.of();
        }
        Map<String, CustomConditionEvaluator> customEvaluators = TipsRebornAPI.getCustomConditions();
        List<TipDefinition> result = new ArrayList<>();
        for (TipDefinition tip : current) {
            if (!cfg.isMuted(tip.id()) && evaluator.evaluate(tip.conditions(), context, customEvaluators)) {
                result.add(tip);
            }
        }
        return result;
    }

    public boolean matchesConditions(TipDefinition tip, ConditionContext context) {
        return tip != null && evaluator.evaluate(tip.conditions(), context, TipsRebornAPI.getCustomConditions());
    }

    private void loadFromResourceManager(ResourceManager resourceManager, Map<TipId, TipDefinition> merged) {
        Map<ResourceLocation, Resource> resources = resourceManager.listResources(
                TipsReborn.MOD_ID,
                location -> location.getPath().toLowerCase(Locale.ROOT).endsWith(".json")
        );

        List<Map.Entry<ResourceLocation, Resource>> sorted = new ArrayList<>(resources.entrySet());
        sorted.sort(Comparator.comparing(e -> e.getKey().toString()));

        for (Map.Entry<ResourceLocation, Resource> entry : sorted) {
            ResourceLocation location = entry.getKey();
            Resource resource = entry.getValue();
            String rawPath = location.getPath();
            if (!rawPath.startsWith(RESOURCE_PREFIX) || rawPath.length() <= RESOURCE_PREFIX.length() + 5) {
                continue;
            }
            String filePath = rawPath.substring(RESOURCE_PREFIX.length(), rawPath.length() - 5);
            TipSourceType sourceType = resolveResourceSourceType(location.getNamespace(), resource);
            String sourceLabel = location + " (" + resource.sourcePackId() + ")";

            try (BufferedReader reader = resource.openAsReader()) {
                String json = reader.lines().collect(Collectors.joining("\n"));
                TipParser.ParseResult result = TipParser.parse(
                        json,
                        location.getNamespace(),
                        filePath,
                        sourceType,
                        sourceLabel
                );
                logParseErrors(result);
                for (TipDefinition tip : result.tips()) {
                    merged.put(tip.id(), tip);
                }
            } catch (IOException e) {
                TipsReborn.LOGGER.warn("Failed to read tip resource {}: {}", sourceLabel, e.getMessage());
            }
        }
    }

    private void loadFromLocalDirectory(Path localDir, Map<TipId, TipDefinition> merged) {
        if (localDir == null || !Files.isDirectory(localDir)) {
            return;
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(localDir)) {
            files = walk
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            TipsReborn.LOGGER.warn("Failed to scan local tips directory {}: {}", localDir, e.getMessage());
            return;
        }

        for (Path file : files) {
            Optional<TipParser.LocalTipLocation> loc = TipParser.deriveLocalNamespaceAndPath(localDir, file);
            if (loc.isEmpty()) {
                TipsReborn.LOGGER.warn("Skipping local tip file with invalid path/namespace: {}", file);
                continue;
            }
            String label = "local:" + localDir.relativize(file).toString().replace('\\', '/');
            try {
                String json = Files.readString(file, StandardCharsets.UTF_8);
                TipParser.ParseResult result = TipParser.parse(
                        json,
                        loc.get().namespace(),
                        loc.get().path(),
                        TipSourceType.LOCAL_FILE,
                        label
                );
                logParseErrors(result);
                for (TipDefinition tip : result.tips()) {
                    merged.put(tip.id(), tip);
                }
            } catch (IOException e) {
                TipsReborn.LOGGER.warn("Failed to read local tip file {}: {}", file, e.getMessage());
            }
        }
    }

    private static TipSourceType resolveResourceSourceType(String namespace, Resource resource) {
        String packId = resource.sourcePackId();
        boolean isExternalPack = packId != null && packId.startsWith("file/");
        if (!isExternalPack && TipsReborn.MOD_ID.equals(namespace)) {
            return TipSourceType.BUILT_IN;
        }
        return TipSourceType.RESOURCE_PACK;
    }

    private static void logParseErrors(TipParser.ParseResult result) {
        for (String error : result.errors()) {
            TipsReborn.LOGGER.warn("Tip parse error: {}", error);
        }
    }

    private static int countNamespaces(List<TipDefinition> tips) {
        Set<String> namespaces = new LinkedHashSet<>();
        for (TipDefinition tip : tips) {
            namespaces.add(tip.id().namespace());
        }
        return namespaces.size();
    }
}
