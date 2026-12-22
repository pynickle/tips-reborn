package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.model.DisplayConditionSet;
import com.euphony.tips_reborn.model.RuleGroup;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.model.TipSourceType;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class TipParser {
    private static final Set<String> KNOWN_CONDITION_KEYS = Set.of(
            "screens", "mod_loaded", "biomes", "dimensions", "advancements", "game_mode", "in_world"
    );

    private TipParser() {
    }

    public record ParseResult(List<TipDefinition> tips, List<String> errors) {
        public ParseResult {
            tips = tips == null ? List.of() : List.copyOf(tips);
            errors = errors == null ? List.of() : List.copyOf(errors);
        }

        public boolean hasErrors() {
            return !errors.isEmpty();
        }
    }

    public record LocalTipLocation(String namespace, String path) {
    }

    public static ParseResult parse(
            String json,
            String namespace,
            String filePath,
            TipSourceType sourceType,
            String sourceLabel
    ) {
        List<TipDefinition> tips = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        String label = sourceLabel == null || sourceLabel.isBlank() ? (namespace + ":" + filePath) : sourceLabel;

        if (!TipId.isValidNamespace(namespace) || !TipId.isValidPath(filePath)) {
            errors.add(label + ": invalid tip namespace/path (" + namespace + ":" + filePath + ")");
            return new ParseResult(tips, errors);
        }
        if (json == null || json.isBlank()) {
            errors.add(label + ": empty JSON content");
            return new ParseResult(tips, errors);
        }

        JsonElement rootElement;
        try {
            rootElement = JsonParser.parseString(json);
        } catch (JsonParseException e) {
            errors.add(label + ": invalid JSON syntax: " + e.getMessage());
            return new ParseResult(tips, errors);
        }

        if (rootElement == null || !rootElement.isJsonObject()) {
            errors.add(label + ": root JSON must be an object");
            return new ParseResult(tips, errors);
        }

        JsonObject root = rootElement.getAsJsonObject();
        if (root.has("tips")) {
            parseBundle(root, namespace, filePath, sourceType, label, tips, errors);
        } else {
            TipId tipId = TipId.of(namespace, filePath);
            parseSingleTip(root, tipId, TipDefaults.EMPTY, sourceType, label, label, tips, errors);
        }

        return new ParseResult(tips, errors);
    }

    public static Optional<LocalTipLocation> deriveLocalNamespaceAndPath(Path rootDir, Path file) {
        if (rootDir == null || file == null) {
            return Optional.empty();
        }
        Path normalizedRoot = rootDir.toAbsolutePath().normalize();
        Path normalizedFile = file.toAbsolutePath().normalize();
        if (!normalizedFile.startsWith(normalizedRoot)) {
            return Optional.empty();
        }

        Path relative = normalizedRoot.relativize(normalizedFile);
        int nameCount = relative.getNameCount();
        if (nameCount == 0) {
            return Optional.empty();
        }

        String fileName = relative.getFileName().toString();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".json") || fileName.length() <= 5) {
            return Optional.empty();
        }

        String namespace;
        StringBuilder pathBuilder = new StringBuilder();
        if (nameCount == 1) {
            namespace = "local";
            pathBuilder.append(stripJsonExtension(fileName));
        } else {
            namespace = relative.getName(0).toString();
            for (int i = 1; i < nameCount; i++) {
                if (i > 1) {
                    pathBuilder.append('/');
                }
                String segment = relative.getName(i).toString();
                if (i == nameCount - 1) {
                    segment = stripJsonExtension(segment);
                }
                pathBuilder.append(segment);
            }
        }

        String path = pathBuilder.toString();
        if (!TipId.isValidNamespace(namespace) || !TipId.isValidPath(path)) {
            return Optional.empty();
        }
        return Optional.of(new LocalTipLocation(namespace, path));
    }

    private static String stripJsonExtension(String fileName) {
        return fileName.substring(0, fileName.length() - 5);
    }

    private static void parseBundle(
            JsonObject root,
            String namespace,
            String filePath,
            TipSourceType sourceType,
            String label,
            List<TipDefinition> tips,
            List<String> errors
    ) {
        JsonElement tipsElement = root.get("tips");
        if (tipsElement == null || !tipsElement.isJsonArray()) {
            errors.add(label + ": 'tips' must be a JSON array");
            return;
        }

        TipDefaults defaults = TipDefaults.EMPTY;
        if (root.has("defaults") && !root.get("defaults").isJsonNull()) {
            if (!root.get("defaults").isJsonObject()) {
                errors.add(label + ": 'defaults' must be a JSON object");
                return;
            }
            Optional<TipDefaults> parsedDefaults = parseDefaults(root.getAsJsonObject("defaults"), label + " (defaults)", errors);
            if (parsedDefaults.isEmpty()) {
                return;
            }
            defaults = parsedDefaults.get();
        }

        JsonArray array = tipsElement.getAsJsonArray();
        for (int i = 0; i < array.size(); i++) {
            String tipLabel = label + "[tips[" + i + "]]";
            JsonElement element = array.get(i);
            if (element == null || !element.isJsonObject()) {
                errors.add(tipLabel + ": bundle tip must be a JSON object");
                continue;
            }
            JsonObject tipObject = element.getAsJsonObject();
            Optional<TipId> tipId = resolveBundleTipId(tipObject, namespace, filePath, i, tipLabel, errors);
            if (tipId.isEmpty()) {
                continue;
            }
            parseSingleTip(tipObject, tipId.get(), defaults, sourceType, label, tipLabel, tips, errors);
        }
    }

    private static Optional<TipId> resolveBundleTipId(
            JsonObject tipObject,
            String namespace,
            String filePath,
            int index,
            String tipLabel,
            List<String> errors
    ) {
        if (!tipObject.has("id") || tipObject.get("id").isJsonNull()) {
            return TipId.tryParse(namespace + ":" + filePath + "#" + index);
        }
        JsonElement idEl = tipObject.get("id");
        if (!idEl.isJsonPrimitive() || !idEl.getAsJsonPrimitive().isString()) {
            errors.add(tipLabel + ": 'id' must be a string");
            return Optional.empty();
        }
        String rawId = idEl.getAsString().trim();
        Optional<TipId> parsed = rawId.contains(":")
                ? TipId.tryParse(rawId)
                : TipId.tryParse(namespace + ":" + rawId);
        if (parsed.isEmpty()) {
            errors.add(tipLabel + ": invalid tip id '" + rawId + "'");
        }
        return parsed;
    }

    private static Optional<TipDefaults> parseDefaults(JsonObject obj, String contextLabel, List<String> errors) {
        List<String> localErrors = new ArrayList<>();

        JsonElement title = null;
        if (obj.has("title") && !obj.get("title").isJsonNull()) {
            if (!isValidComponentJson(obj.get("title"))) {
                localErrors.add(contextLabel + ": 'title' must be a JSON text component (string, object, or array)");
            } else {
                title = obj.get("title");
            }
        }

        TipId category = null;
        if (obj.has("category") && !obj.get("category").isJsonNull()) {
            category = parseCategory(obj.get("category"), contextLabel, localErrors);
        }

        int weight = 1;
        if (obj.has("weight") && !obj.get("weight").isJsonNull()) {
            Integer parsedWeight = parsePositiveInt(obj.get("weight"), "weight", contextLabel, localErrors);
            if (parsedWeight != null) {
                weight = parsedWeight;
            }
        }

        Integer cycleTimeMs = null;
        if (obj.has("cycle_time") && !obj.get("cycle_time").isJsonNull()) {
            cycleTimeMs = parsePositiveInt(obj.get("cycle_time"), "cycle_time", contextLabel, localErrors);
        }

        DisplayConditionSet conditions = DisplayConditionSet.EMPTY;
        if (obj.has("conditions") && !obj.get("conditions").isJsonNull()) {
            conditions = parseConditions(obj.get("conditions"), DisplayConditionSet.EMPTY, contextLabel, localErrors);
        }

        if (!localErrors.isEmpty()) {
            errors.addAll(localErrors);
            return Optional.empty();
        }
        return Optional.of(new TipDefaults(title, category, weight, cycleTimeMs, conditions));
    }

    private static void parseSingleTip(
            JsonObject obj,
            TipId tipId,
            TipDefaults defaults,
            TipSourceType sourceType,
            String sourceLabel,
            String contextLabel,
            List<TipDefinition> tips,
            List<String> errors
    ) {
        List<String> localErrors = new ArrayList<>();

        if (!obj.has("text") || obj.get("text").isJsonNull()) {
            localErrors.add(contextLabel + ": missing required 'text' field");
        } else if (!isValidComponentJson(obj.get("text"))) {
            localErrors.add(contextLabel + ": 'text' must be a JSON text component (string, object, or array)");
        }

        JsonElement title = defaults.title;
        if (obj.has("title")) {
            JsonElement titleEl = obj.get("title");
            if (titleEl.isJsonNull()) {
                title = null;
            } else if (!isValidComponentJson(titleEl)) {
                localErrors.add(contextLabel + ": 'title' must be a JSON text component (string, object, or array)");
            } else {
                title = titleEl;
            }
        }

        TipId category = defaults.category;
        if (obj.has("category")) {
            JsonElement catEl = obj.get("category");
            if (catEl.isJsonNull()) {
                category = null;
            } else {
                category = parseCategory(catEl, contextLabel, localErrors);
            }
        }

        int weight = defaults.weight;
        if (obj.has("weight") && !obj.get("weight").isJsonNull()) {
            Integer parsedWeight = parsePositiveInt(obj.get("weight"), "weight", contextLabel, localErrors);
            if (parsedWeight != null) {
                weight = parsedWeight;
            }
        }

        Integer cycleTimeMs = defaults.cycleTimeMs;
        if (obj.has("cycle_time")) {
            JsonElement cycleEl = obj.get("cycle_time");
            if (cycleEl.isJsonNull()) {
                cycleTimeMs = null;
            } else {
                cycleTimeMs = parsePositiveInt(cycleEl, "cycle_time", contextLabel, localErrors);
            }
        }

        DisplayConditionSet conditions = defaults.conditions;
        if (obj.has("conditions")) {
            JsonElement condEl = obj.get("conditions");
            if (condEl.isJsonNull()) {
                conditions = DisplayConditionSet.EMPTY;
            } else {
                conditions = parseConditions(condEl, defaults.conditions, contextLabel, localErrors);
            }
        }

        if (!localErrors.isEmpty()) {
            errors.addAll(localErrors);
            return;
        }

        tips.add(new TipDefinition(
                tipId,
                obj.get("text"),
                title,
                category,
                weight,
                cycleTimeMs,
                conditions,
                sourceType,
                sourceLabel
        ));
    }

    private static boolean isValidComponentJson(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return false;
        }
        if (element.isJsonObject() || element.isJsonArray()) {
            return true;
        }
        return element.isJsonPrimitive() && element.getAsJsonPrimitive().isString();
    }

    private static TipId parseCategory(JsonElement element, String contextLabel, List<String> errors) {
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            errors.add(contextLabel + ": 'category' must be a string");
            return null;
        }
        String raw = element.getAsString().trim();
        Optional<TipId> parsed = TipId.tryParse(raw);
        if (parsed.isEmpty()) {
            errors.add(contextLabel + ": invalid category id '" + raw + "'");
            return null;
        }
        return parsed.get();
    }

    private static Integer parsePositiveInt(JsonElement element, String fieldName, String contextLabel, List<String> errors) {
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            errors.add(contextLabel + ": '" + fieldName + "' must be a positive integer");
            return null;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        double raw = primitive.getAsDouble();
        if (!Double.isFinite(raw) || raw != Math.floor(raw) || raw < 1 || raw > Integer.MAX_VALUE) {
            errors.add(contextLabel + ": '" + fieldName + "' must be a positive integer >= 1");
            return null;
        }
        return (int) raw;
    }

    private static DisplayConditionSet parseConditions(
            JsonElement element,
            DisplayConditionSet base,
            String contextLabel,
            List<String> errors
    ) {
        if (!element.isJsonObject()) {
            errors.add(contextLabel + ": 'conditions' must be a JSON object");
            return base;
        }
        JsonObject obj = element.getAsJsonObject();

        RuleGroup screens = parseMergedRuleGroup(obj, "screens", base.screens(), contextLabel, errors);
        RuleGroup modLoaded = parseMergedRuleGroup(obj, "mod_loaded", base.modLoaded(), contextLabel, errors);
        RuleGroup biomes = parseMergedRuleGroup(obj, "biomes", base.biomes(), contextLabel, errors);
        RuleGroup dimensions = parseMergedRuleGroup(obj, "dimensions", base.dimensions(), contextLabel, errors);
        RuleGroup advancements = parseMergedRuleGroup(obj, "advancements", base.advancements(), contextLabel, errors);
        RuleGroup gameMode = parseMergedRuleGroup(obj, "game_mode", base.gameMode(), contextLabel, errors);

        Boolean inWorld = base.inWorld();
        if (obj.has("in_world")) {
            JsonElement inWorldEl = obj.get("in_world");
            if (inWorldEl.isJsonNull()) {
                inWorld = null;
            } else if (inWorldEl.isJsonPrimitive() && inWorldEl.getAsJsonPrimitive().isBoolean()) {
                inWorld = inWorldEl.getAsBoolean();
            } else {
                errors.add(contextLabel + ": 'conditions.in_world' must be a boolean");
            }
        }

        Map<String, JsonElement> custom = new LinkedHashMap<>(base.customConditions());
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            String key = entry.getKey();
            if (KNOWN_CONDITION_KEYS.contains(key)) {
                continue;
            }
            if (entry.getValue() == null || entry.getValue().isJsonNull()) {
                custom.remove(key);
            } else {
                custom.put(key, entry.getValue());
            }
        }

        return new DisplayConditionSet(
                screens,
                modLoaded,
                biomes,
                dimensions,
                advancements,
                gameMode,
                inWorld,
                Collections.unmodifiableMap(custom)
        );
    }

    private static RuleGroup parseMergedRuleGroup(
            JsonObject conditionsObj,
            String key,
            RuleGroup fallback,
            String contextLabel,
            List<String> errors
    ) {
        if (!conditionsObj.has(key)) {
            return fallback;
        }
        JsonElement el = conditionsObj.get(key);
        if (el.isJsonNull()) {
            return RuleGroup.EMPTY;
        }
        if (!el.isJsonObject()) {
            errors.add(contextLabel + ": 'conditions." + key + "' must be a JSON object");
            return fallback;
        }
        JsonObject groupObj = el.getAsJsonObject();
        Set<String> anyOf = parseStringSet(groupObj, "any_of", contextLabel + ".conditions." + key, errors);
        Set<String> allOf = parseStringSet(groupObj, "all_of", contextLabel + ".conditions." + key, errors);
        Set<String> noneOf = parseStringSet(groupObj, "none_of", contextLabel + ".conditions." + key, errors);
        return new RuleGroup(anyOf, allOf, noneOf);
    }

    private static Set<String> parseStringSet(
            JsonObject groupObj,
            String key,
            String contextLabel,
            List<String> errors
    ) {
        if (!groupObj.has(key) || groupObj.get(key).isJsonNull()) {
            return Set.of();
        }
        JsonElement el = groupObj.get(key);
        if (!el.isJsonArray()) {
            errors.add(contextLabel + "." + key + ": expected array of strings");
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (JsonElement item : el.getAsJsonArray()) {
            if (item == null || !item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
                errors.add(contextLabel + "." + key + ": every item must be a string");
                continue;
            }
            String value = item.getAsString().trim();
            if (!value.isEmpty()) {
                result.add(value);
            }
        }
        return result;
    }

    private record TipDefaults(
            JsonElement title,
            TipId category,
            int weight,
            Integer cycleTimeMs,
            DisplayConditionSet conditions
    ) {
        static final TipDefaults EMPTY = new TipDefaults(null, null, 1, null, DisplayConditionSet.EMPTY);
    }
}
