package com.euphony.tips_reborn.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public record TipCategory(TipId id, String translationKey, int accentColor) {
    public static final TipCategory GENERAL = builtIn("general", 0xE6C96E);
    public static final TipCategory COMBAT = builtIn("combat", 0xE05A5A);
    public static final TipCategory EXPLORATION = builtIn("exploration", 0x5AB87A);
    public static final TipCategory BUILDING = builtIn("building", 0xD99452);
    public static final TipCategory REDSTONE = builtIn("redstone", 0xE84343);
    public static final TipCategory MECHANICS = builtIn("mechanics", 0x5CA8E6);
    public static final TipCategory CONTROLS = builtIn("controls", 0xB07CE8);

    private static final List<TipCategory> BUILT_INS = List.of(
            GENERAL, COMBAT, EXPLORATION, BUILDING, REDSTONE, MECHANICS, CONTROLS
    );

    private static final Map<TipId, TipCategory> BUILT_IN_BY_ID = createBuiltInMap();

    public TipCategory {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(translationKey, "translationKey");
        accentColor = accentColor & 0xFFFFFF;
    }

    private static TipCategory builtIn(String path, int accentColor) {
        TipId tipId = TipId.of("tips_reborn", path);
        return new TipCategory(tipId, "tips_reborn.category." + path, accentColor);
    }

    private static Map<TipId, TipCategory> createBuiltInMap() {
        Map<TipId, TipCategory> map = new LinkedHashMap<>();
        for (TipCategory category : BUILT_INS) {
            map.put(category.id(), category);
        }
        return Map.copyOf(map);
    }

    public static List<TipCategory> builtIns() {
        return BUILT_INS;
    }

    public static Optional<TipCategory> findBuiltIn(TipId id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BUILT_IN_BY_ID.get(id));
    }

    public static TipCategory resolve(TipId id) {
        if (id == null) {
            return GENERAL;
        }
        TipCategory known = BUILT_IN_BY_ID.get(id);
        if (known != null) {
            return known;
        }
        String key = id.namespace() + ".category." + id.path();
        return new TipCategory(id, key, GENERAL.accentColor());
    }
}
