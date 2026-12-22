package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.api.CustomConditionEvaluator;
import com.euphony.tips_reborn.api.TipsRebornAPI;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.model.ScreenTarget;
import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.model.TipSourceType;
import com.euphony.tips_reborn.platform.Platform;
import com.euphony.tips_reborn.service.DisplayConditionEvaluator;
import com.euphony.tips_reborn.service.TipCategoryParser;
import com.euphony.tips_reborn.service.TipCategoryRegistry;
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
 * Loads, merges, caches, and evaluates all {@link TipCategory} and {@link TipDefinition} entries
 * from Resource Packs and the local configuration directory.
 */
public final class TipManager {
    public static final TipManager INSTANCE = new TipManager();
    private static final String RESOURCE_PREFIX = "tips_reborn/";
    private static final String CATEGORIES_RESOURCE_DIR = "tips_reborn_categories";
    private static final String CATEGORIES_RESOURCE_PREFIX = CATEGORIES_RESOURCE_DIR + "/";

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
        Map<TipId, TipCategory> loadedCategories = new LinkedHashMap<>();
        if (resourceManager != null) {
            loadCategoriesFromResourceManager(resourceManager, loadedCategories);
        }
        loadCategoriesFromLocalConfig(
                TipsRebornConfig.getLocalCategoriesFile(),
                TipsRebornConfig.getLocalCategoriesDir(),
                loadedCategories
        );
        TipCategoryRegistry.INSTANCE.replaceLoadedCategories(loadedCategories.values());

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

        TipsReborn.LOGGER.info(
                "Loaded {} tips across {} sources ({} custom categories)",
                loaded.size(),
                countSources(loaded),
                loadedCategories.size()
        );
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
            if (!cfg.isMuted(tip) && evaluator.evaluate(tip.conditions(), context, customEvaluators)) {
                result.add(tip);
            }
        }
        return result;
    }

    public boolean matchesConditions(TipDefinition tip, ConditionContext context) {
        return tip != null && evaluator.evaluate(tip.conditions(), context, TipsRebornAPI.getCustomConditions());
    }

    private void loadCategoriesFromResourceManager(
            ResourceManager resourceManager,
            Map<TipId, TipCategory> merged
    ) {
        Map<ResourceLocation, Resource> resources = resourceManager.listResources(
                CATEGORIES_RESOURCE_DIR,
                location -> location.getPath().toLowerCase(Locale.ROOT).endsWith(".json")
        );

        List<Map.Entry<ResourceLocation, Resource>> sorted = new ArrayList<>(resources.entrySet());
        sorted.sort(Comparator.comparing(e -> e.getKey().toString()));

        for (Map.Entry<ResourceLocation, Resource> entry : sorted) {
            ResourceLocation location = entry.getKey();
            Resource resource = entry.getValue();
            String rawPath = location.getPath();
            if (!rawPath.startsWith(CATEGORIES_RESOURCE_PREFIX)
                    || rawPath.length() <= CATEGORIES_RESOURCE_PREFIX.length() + 5) {
                continue;
            }
            String filePath = rawPath.substring(CATEGORIES_RESOURCE_PREFIX.length(), rawPath.length() - 5);
            Optional<TipId> defaultId = TipId.tryParse(location.getNamespace() + ":" + filePath);
            String sourceLabel = location + " (" + resource.sourcePackId() + ")";

            try (BufferedReader reader = resource.openAsReader()) {
                String json = reader.lines().collect(Collectors.joining("\n"));
                TipCategoryParser.ParseResult result = TipCategoryParser.parse(
                        json,
                        location.getNamespace(),
                        defaultId.orElse(null),
                        sourceLabel
                );
                logCategoryParseErrors(result);
                for (TipCategory category : result.categories()) {
                    merged.put(category.id(), category);
                }
            } catch (IOException e) {
                TipsReborn.LOGGER.warn("Failed to read category resource {}: {}", sourceLabel, e.getMessage());
            }
        }
    }

    private void loadCategoriesFromLocalConfig(
            Path categoriesFile,
            Path categoriesDir,
            Map<TipId, TipCategory> merged
    ) {
        if (categoriesFile != null && Files.isRegularFile(categoriesFile)) {
            try {
                String json = Files.readString(categoriesFile, StandardCharsets.UTF_8);
                TipCategoryParser.ParseResult result = TipCategoryParser.parse(
                        json,
                        "local",
                        null,
                        "local:categories.json"
                );
                logCategoryParseErrors(result);
                for (TipCategory category : result.categories()) {
                    merged.put(category.id(), category);
                }
            } catch (IOException e) {
                TipsReborn.LOGGER.warn("Failed to read local categories file {}: {}", categoriesFile, e.getMessage());
            }
        }

        if (categoriesDir == null || !Files.isDirectory(categoriesDir)) {
            return;
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(categoriesDir)) {
            files = walk
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            TipsReborn.LOGGER.warn("Failed to scan local categories directory {}: {}", categoriesDir, e.getMessage());
            return;
        }

        for (Path file : files) {
            Optional<TipId> defaultId = TipCategoryParser.deriveLocalCategoryId(categoriesDir, file);
            if (defaultId.isEmpty()) {
                TipsReborn.LOGGER.warn("Skipping local category file with invalid path/namespace: {}", file);
                continue;
            }
            String label = "local:categories/" + categoriesDir.relativize(file).toString().replace('\\', '/');
            try {
                String json = Files.readString(file, StandardCharsets.UTF_8);
                TipCategoryParser.ParseResult result = TipCategoryParser.parse(
                        json,
                        defaultId.get().namespace(),
                        defaultId.get(),
                        label
                );
                logCategoryParseErrors(result);
                for (TipCategory category : result.categories()) {
                    merged.put(category.id(), category);
                }
            } catch (IOException e) {
                TipsReborn.LOGGER.warn("Failed to read local category file {}: {}", file, e.getMessage());
            }
        }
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

    private static void logCategoryParseErrors(TipCategoryParser.ParseResult result) {
        for (String error : result.errors()) {
            TipsReborn.LOGGER.warn("Category parse error: {}", error);
        }
    }

    private static int countSources(List<TipDefinition> tips) {
        Set<String> sources = new LinkedHashSet<>();
        for (TipDefinition tip : tips) {
            sources.add(tip.id().namespace());
        }
        return sources.size();
    }
}
