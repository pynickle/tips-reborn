package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.api.CustomConditionEvaluator;
import com.euphony.tips_reborn.api.TipsRebornAPI;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.model.ScreenPositionOverride;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;

import java.io.BufferedReader;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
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
    private static final int MAX_BIOME_CACHE_SIZE = 256;
    private static final int MAX_DIM_TYPE_CACHE_SIZE = 64;

    private record CachedBiomeData(String biomeId, Set<String> biomeTags) {
    }

    private record CachedDimensionTypeData(String dimensionTypeId, Set<String> dimensionTags) {
    }

    public record FrameEvaluation(
            ConditionContext context,
            boolean blacklisted,
            List<TipDefinition> eligible,
            ScreenPositionOverride effectivePosition
    ) {
    }

    private final DisplayConditionEvaluator evaluator = new DisplayConditionEvaluator();
    private final AtomicLong reloadVersion = new AtomicLong(1L);
    private volatile List<TipDefinition> allTips = List.of();
    private volatile boolean hasAnyCustomConditions = false;

    // Client-thread runtime caches cleared on reload & disconnect
    private final IdentityHashMap<Holder<Biome>, CachedBiomeData> biomeCache = new IdentityHashMap<>();
    private final IdentityHashMap<Holder<DimensionType>, CachedDimensionTypeData> dimensionTypeCache = new IdentityHashMap<>();
    private WeakReference<Level> lastBiomeLevel = new WeakReference<>(null);
    private int lastBiomeQuarterX = Integer.MIN_VALUE;
    private int lastBiomeQuarterY = Integer.MIN_VALUE;
    private int lastBiomeQuarterZ = Integer.MIN_VALUE;
    private CachedBiomeData lastBiomeData;

    // Per-frame evaluation cache (avoids rebuilding context/eligible/position every steady frame)
    private WeakReference<Screen> cachedFrameScreen = new WeakReference<>(null);
    private int cachedFrameScreenW = -1;
    private int cachedFrameScreenH = -1;
    private boolean cachedFrameInWorld;
    private GameType cachedFrameGameMode;
    private String cachedFrameBiomeId;
    private ResourceKey<Level> cachedFrameDimensionKey;
    private Holder<DimensionType> cachedFrameDimensionTypeHolder;
    private long cachedFrameAdvancementVersion = -1L;
    private long cachedFrameConfigVersion = -1L;
    private long cachedFrameReloadVersion = -1L;
    private long cachedFrameApiVersion = -1L;
    private FrameEvaluation cachedFrameEvaluation;

    private TipManager() {
    }

    public DisplayConditionEvaluator getEvaluator() {
        return evaluator;
    }

    public List<TipDefinition> getAllTips() {
        return allTips;
    }

    public long getReloadVersion() {
        return reloadVersion.get();
    }

    public void onDisconnect() {
        clearRuntimeCaches();
    }

    public void clearRuntimeCaches() {
        biomeCache.clear();
        dimensionTypeCache.clear();
        lastBiomeLevel = new WeakReference<>(null);
        lastBiomeQuarterX = Integer.MIN_VALUE;
        lastBiomeQuarterY = Integer.MIN_VALUE;
        lastBiomeQuarterZ = Integer.MIN_VALUE;
        lastBiomeData = null;
        cachedFrameScreen = new WeakReference<>(null);
        cachedFrameEvaluation = null;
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
        boolean customPresent = false;
        for (TipDefinition tip : loaded) {
            if (!tip.conditions().customConditions().isEmpty()) {
                customPresent = true;
                break;
            }
        }
        this.hasAnyCustomConditions = customPresent;
        reloadVersion.incrementAndGet();
        clearRuntimeCaches();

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

    /**
     * Evaluates and caches the active screen's {@link ConditionContext}, blacklist state,
     * eligible tips list, and effective position override with zero steady-frame allocations.
     */
    public FrameEvaluation evaluateScreenFrame(Minecraft mc, Screen screen, TipsRebornConfig config) {
        TipsRebornConfig cfg = config == null ? TipsRebornConfig.defaultSnapshot() : config;
        boolean inWorld = mc != null && mc.level != null && mc.player != null;
        GameType gameMode = (inWorld && mc.gameMode != null) ? mc.gameMode.getPlayerMode() : null;
        CachedBiomeData biomeData = inWorld ? resolveBiomeData(mc.level, mc.player.blockPosition()) : null;
        String biomeId = biomeData != null ? biomeData.biomeId() : null;
        ResourceKey<Level> dimensionKey = inWorld ? mc.level.dimension() : null;
        Holder<DimensionType> dimensionTypeHolder = inWorld ? mc.level.dimensionTypeRegistration() : null;

        long advVersion = AdvancementCache.getVersion();
        long cfgVersion = TipsRebornConfig.getVersion();
        long relVersion = reloadVersion.get();
        long apiVersion = TipsRebornAPI.getVersion();
        int screenW = screen != null ? screen.width : -1;
        int screenH = screen != null ? screen.height : -1;

        FrameEvaluation prev = cachedFrameEvaluation;
        boolean keysMatch = prev != null
                && cachedFrameScreen.get() == screen
                && cachedFrameScreenW == screenW
                && cachedFrameScreenH == screenH
                && cachedFrameInWorld == inWorld
                && cachedFrameGameMode == gameMode
                && Objects.equals(cachedFrameBiomeId, biomeId)
                && cachedFrameDimensionKey == dimensionKey
                && cachedFrameDimensionTypeHolder == dimensionTypeHolder
                && cachedFrameAdvancementVersion == advVersion
                && cachedFrameConfigVersion == cfgVersion
                && cachedFrameReloadVersion == relVersion
                && cachedFrameApiVersion == apiVersion;

        if (keysMatch) {
            if (!hasAnyCustomConditions || prev.blacklisted()) {
                return prev;
            }
            List<TipDefinition> refreshedEligible = getEligibleTips(prev.context(), cfg);
            return new FrameEvaluation(prev.context(), false, refreshedEligible, prev.effectivePosition());
        }

        ConditionContext context = buildContextWithBiomeData(mc, screen, cfg, inWorld, gameMode, biomeData, dimensionKey, dimensionTypeHolder);
        boolean blacklisted = VanillaScreenRegistry.isBlacklisted(context.screenTarget(), cfg, evaluator);
        List<TipDefinition> eligible = blacklisted ? List.of() : getEligibleTips(context, cfg);
        ScreenPositionOverride effectivePos = blacklisted
                ? new ScreenPositionOverride(cfg.anchor, cfg.offsetX, cfg.offsetY)
                : cfg.resolveEffectivePosition(context.screenTarget(), evaluator);

        FrameEvaluation next = new FrameEvaluation(context, blacklisted, eligible, effectivePos);
        cachedFrameScreen = new WeakReference<>(screen);
        cachedFrameScreenW = screenW;
        cachedFrameScreenH = screenH;
        cachedFrameInWorld = inWorld;
        cachedFrameGameMode = gameMode;
        cachedFrameBiomeId = biomeId;
        cachedFrameDimensionKey = dimensionKey;
        cachedFrameDimensionTypeHolder = dimensionTypeHolder;
        cachedFrameAdvancementVersion = advVersion;
        cachedFrameConfigVersion = cfgVersion;
        cachedFrameReloadVersion = relVersion;
        cachedFrameApiVersion = apiVersion;
        cachedFrameEvaluation = next;
        return next;
    }

    public ConditionContext buildContext(Minecraft mc, Screen screen) {
        TipsRebornConfig config = TipsRebornConfig.get();
        boolean inWorld = mc != null && mc.level != null && mc.player != null;
        GameType gameMode = (inWorld && mc.gameMode != null) ? mc.gameMode.getPlayerMode() : null;
        CachedBiomeData biomeData = inWorld ? resolveBiomeData(mc.level, mc.player.blockPosition()) : null;
        ResourceKey<Level> dimensionKey = inWorld ? mc.level.dimension() : null;
        Holder<DimensionType> dimensionTypeHolder = inWorld ? mc.level.dimensionTypeRegistration() : null;
        return buildContextWithBiomeData(mc, screen, config, inWorld, gameMode, biomeData, dimensionKey, dimensionTypeHolder);
    }

    private ConditionContext buildContextWithBiomeData(
            Minecraft mc,
            Screen screen,
            TipsRebornConfig config,
            boolean inWorld,
            GameType gameMode,
            CachedBiomeData biomeData,
            ResourceKey<Level> dimensionKey,
            Holder<DimensionType> dimensionTypeHolder
    ) {
        ScreenTarget screenTarget = screen != null
                ? VanillaScreenRegistry.buildScreenTarget(screen, config, evaluator)
                : null;

        ConditionContext.Builder builder = ConditionContext.builder()
                .screenTarget(screenTarget)
                .loadedModIds(Platform.getModIds());

        if (inWorld && mc != null && mc.level != null) {
            builder.inWorld(true);
            if (gameMode != null) {
                builder.gameMode(gameMode.getName());
            }
            if (biomeData != null) {
                builder.biomeId(biomeData.biomeId());
                if (!biomeData.biomeTags().isEmpty()) {
                    builder.biomeTags(biomeData.biomeTags());
                }
            }
            if (dimensionKey != null) {
                builder.dimensionId(dimensionKey.location().toString());
            }
            CachedDimensionTypeData dimData = resolveDimensionTypeData(dimensionTypeHolder);
            if (dimData != null) {
                builder.dimensionTypeId(dimData.dimensionTypeId());
                if (!dimData.dimensionTags().isEmpty()) {
                    builder.dimensionTags(dimData.dimensionTags());
                }
            }
            builder.completedAdvancements(AdvancementCache.getCompleted());
        } else {
            builder.inWorld(false);
        }

        return builder.build();
    }

    private CachedBiomeData resolveBiomeData(Level level, BlockPos pos) {
        if (level == null || pos == null) {
            return null;
        }
        int qx = pos.getX() >> 2;
        int qy = pos.getY() >> 2;
        int qz = pos.getZ() >> 2;
        if (lastBiomeLevel.get() == level
                && qx == lastBiomeQuarterX
                && qy == lastBiomeQuarterY
                && qz == lastBiomeQuarterZ
                && lastBiomeData != null) {
            return lastBiomeData;
        }

        Holder<Biome> holder = level.getBiome(pos);
        CachedBiomeData cached = biomeCache.get(holder);
        if (cached == null) {
            if (biomeCache.size() >= MAX_BIOME_CACHE_SIZE) {
                biomeCache.clear();
            }
            String id = holder.unwrapKey().map(k -> k.location().toString()).orElse(null);
            List<String> tagList = holder.tags().map(tag -> tag.location().toString()).toList();
            Set<String> frozenTags = ConditionContext.freezeClean(tagList);
            cached = new CachedBiomeData(id, frozenTags);
            biomeCache.put(holder, cached);
        }

        lastBiomeLevel = new WeakReference<>(level);
        lastBiomeQuarterX = qx;
        lastBiomeQuarterY = qy;
        lastBiomeQuarterZ = qz;
        lastBiomeData = cached;
        return cached;
    }

    private CachedDimensionTypeData resolveDimensionTypeData(Holder<DimensionType> holder) {
        if (holder == null) {
            return null;
        }
        CachedDimensionTypeData cached = dimensionTypeCache.get(holder);
        if (cached == null) {
            if (dimensionTypeCache.size() >= MAX_DIM_TYPE_CACHE_SIZE) {
                dimensionTypeCache.clear();
            }
            String id = holder.unwrapKey().map(k -> k.location().toString()).orElse(null);
            List<String> tagList = holder.tags().map(tag -> tag.location().toString()).toList();
            Set<String> frozenTags = ConditionContext.freezeClean(tagList);
            cached = new CachedDimensionTypeData(id, frozenTags);
            dimensionTypeCache.put(holder, cached);
        }
        return cached;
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
        return result.isEmpty() ? List.of() : List.copyOf(result);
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
        if (TipsReborn.MOD_ID.equals(namespace) && isBuiltInPackId(resource.sourcePackId())) {
            return TipSourceType.BUILT_IN;
        }
        return TipSourceType.RESOURCE_PACK;
    }

    static boolean isBuiltInPackId(String packId) {
        if (packId == null || packId.isBlank()) {
            return false;
        }
        String normalized = packId.trim().toLowerCase(Locale.ROOT);
        return normalized.equals(TipsReborn.MOD_ID)
                || normalized.equals("mod/" + TipsReborn.MOD_ID)
                || normalized.equals("mod:" + TipsReborn.MOD_ID)
                || normalized.equals("fabric")
                || normalized.equals("mod_resources")
                || normalized.equals("vanilla");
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
