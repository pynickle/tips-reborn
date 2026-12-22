package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipId;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Pure JSON parser for custom {@link TipCategory} definitions supporting single-category files,
 * {@code "categories": [...]} bundle arrays, and {@code { "<id>": { ... } }} object maps.
 */
public final class TipCategoryParser {
    private TipCategoryParser() {
    }

    public record ParseResult(List<TipCategory> categories, List<String> errors) {
        public ParseResult {
            categories = categories == null ? List.of() : List.copyOf(categories);
            errors = errors == null ? List.of() : List.copyOf(errors);
        }

        public boolean hasErrors() {
            return !errors.isEmpty();
        }
    }

    /**
     * Parses a category JSON document.
     *
     * @param json             raw JSON string
     * @param defaultNamespace fallback namespace for bare IDs (may be null)
     * @param defaultId        inferred ID from file path for single-category files (null for map/bundle files like {@code categories.json})
     * @param sourceLabel      label for warning/error messages
     */
    public static ParseResult parse(
            String json,
            String defaultNamespace,
            TipId defaultId,
            String sourceLabel
    ) {
        List<TipCategory> categories = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        String label = (sourceLabel == null || sourceLabel.isBlank())
                ? (defaultId != null ? defaultId.toString() : "categories")
                : sourceLabel;

        if (json == null || json.isBlank()) {
            errors.add(label + ": empty JSON content");
            return new ParseResult(categories, errors);
        }

        JsonElement rootElement;
        try {
            rootElement = JsonParser.parseString(json);
        } catch (JsonParseException e) {
            errors.add(label + ": invalid JSON syntax: " + e.getMessage());
            return new ParseResult(categories, errors);
        }

        if (rootElement == null || !rootElement.isJsonObject()) {
            errors.add(label + ": root JSON must be an object");
            return new ParseResult(categories, errors);
        }

        JsonObject root = rootElement.getAsJsonObject();
        if (root.has("categories")) {
            parseBundleArray(root.get("categories"), defaultNamespace, label, categories, errors);
        } else if (defaultId != null && isSingleCategoryObject(root)) {
            parseCategoryObject(root, defaultNamespace, defaultId, label, categories, errors);
        } else if (defaultId == null && root.entrySet().isEmpty()) {
            // Empty categories.json map is valid
            return new ParseResult(categories, errors);
        } else if (defaultId == null || isCategoryMapObject(root)) {
            parseObjectMap(root, defaultNamespace, label, categories, errors);
        } else {
            parseCategoryObject(root, defaultNamespace, defaultId, label, categories, errors);
        }

        return new ParseResult(categories, errors);
    }

    public static Optional<TipId> deriveLocalCategoryId(Path rootDir, Path file) {
        return TipParser.deriveLocalNamespaceAndPath(rootDir, file)
                .map(loc -> TipId.of(loc.namespace(), loc.path()));
    }

    /**
     * Parses an RGB color value from {@code "#RRGGBB"}, {@code "0xRRGGBB"}, {@code "RRGGBB"}, or an integer primitive.
     */
    public static Optional<Integer> parseColor(JsonElement element) {
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return Optional.empty();
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (primitive.isNumber()) {
            double raw = primitive.getAsDouble();
            if (!Double.isFinite(raw) || raw != Math.floor(raw) || raw < 0 || raw > 0xFFFFFFFFL) {
                return Optional.empty();
            }
            return Optional.of((int) ((long) raw & 0xFFFFFFL));
        }
        if (primitive.isString()) {
            String raw = primitive.getAsString().trim();
            if (raw.startsWith("#")) {
                raw = raw.substring(1);
            } else if (raw.startsWith("0x") || raw.startsWith("0X")) {
                raw = raw.substring(2);
            }
            if (raw.length() != 6) {
                return Optional.empty();
            }
            try {
                return Optional.of(Integer.parseInt(raw, 16) & 0xFFFFFF);
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    private static boolean isSingleCategoryObject(JsonObject root) {
        if (root.entrySet().isEmpty()) {
            return true;
        }
        return root.has("title") || root.has("color") || root.has("id") || root.has("translation_key");
    }

    private static boolean isCategoryMapObject(JsonObject root) {
        if (root.entrySet().isEmpty()) {
            return false;
        }
        for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                return false;
            }
            if (TipId.tryParse(entry.getKey()).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static void parseBundleArray(
            JsonElement arrayEl,
            String defaultNamespace,
            String label,
            List<TipCategory> out,
            List<String> errors
    ) {
        if (arrayEl == null || !arrayEl.isJsonArray()) {
            errors.add(label + ": 'categories' must be a JSON array");
            return;
        }
        JsonArray array = arrayEl.getAsJsonArray();
        for (int i = 0; i < array.size(); i++) {
            String entryLabel = label + "[categories[" + i + "]]";
            JsonElement item = array.get(i);
            if (item == null || !item.isJsonObject()) {
                errors.add(entryLabel + ": category entry must be a JSON object");
                continue;
            }
            parseCategoryObject(item.getAsJsonObject(), defaultNamespace, null, entryLabel, out, errors);
        }
    }

    private static void parseObjectMap(
            JsonObject root,
            String defaultNamespace,
            String label,
            List<TipCategory> out,
            List<String> errors
    ) {
        for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
            String rawKey = entry.getKey();
            String entryLabel = label + "[" + rawKey + "]";
            JsonElement val = entry.getValue();
            if (val == null || !val.isJsonObject()) {
                errors.add(entryLabel + ": category value must be a JSON object");
                continue;
            }
            Optional<TipId> id = resolveId(rawKey, defaultNamespace);
            if (id.isEmpty()) {
                errors.add(entryLabel + ": invalid category id '" + rawKey + "'");
                continue;
            }
            parseCategoryObject(val.getAsJsonObject(), defaultNamespace, id.get(), entryLabel, out, errors);
        }
    }

    private static void parseCategoryObject(
            JsonObject obj,
            String defaultNamespace,
            TipId fallbackId,
            String contextLabel,
            List<TipCategory> out,
            List<String> errors
    ) {
        List<String> localErrors = new ArrayList<>();

        TipId id = fallbackId;
        if (obj.has("id") && !obj.get("id").isJsonNull()) {
            JsonElement idEl = obj.get("id");
            if (!idEl.isJsonPrimitive() || !idEl.getAsJsonPrimitive().isString()) {
                localErrors.add(contextLabel + ": 'id' must be a string");
            } else {
                String rawId = idEl.getAsString().trim();
                Optional<TipId> parsed = resolveId(rawId, defaultNamespace);
                if (parsed.isEmpty()) {
                    localErrors.add(contextLabel + ": invalid category id '" + rawId + "'");
                } else {
                    id = parsed.get();
                }
            }
        }
        if (id == null) {
            localErrors.add(contextLabel + ": missing required 'id' field");
        }

        JsonElement titleJson = null;
        if (obj.has("title") && !obj.get("title").isJsonNull()) {
            JsonElement titleEl = obj.get("title");
            if (!isValidComponentJson(titleEl)) {
                localErrors.add(contextLabel + ": 'title' must be a JSON text component (string, object, or array)");
            } else {
                titleJson = titleEl;
            }
        }

        String translationKey = null;
        if (obj.has("translation_key") && !obj.get("translation_key").isJsonNull()) {
            JsonElement keyEl = obj.get("translation_key");
            if (!keyEl.isJsonPrimitive() || !keyEl.getAsJsonPrimitive().isString()) {
                localErrors.add(contextLabel + ": 'translation_key' must be a string");
            } else {
                translationKey = keyEl.getAsString().trim();
            }
        }

        Integer parsedColor = null;
        if (obj.has("color") && !obj.get("color").isJsonNull()) {
            Optional<Integer> color = parseColor(obj.get("color"));
            if (color.isEmpty()) {
                localErrors.add(contextLabel + ": invalid 'color' value '" + obj.get("color") + "' (expected #RRGGBB, 0xRRGGBB, RRGGBB, or RGB integer)");
            } else {
                parsedColor = color.get();
            }
        }

        if (!localErrors.isEmpty()) {
            errors.addAll(localErrors);
            return;
        }

        int accentColor = parsedColor != null ? parsedColor : TipCategory.deterministicAccentColor(id);
        out.add(new TipCategory(id, titleJson, translationKey, accentColor));
    }

    private static Optional<TipId> resolveId(String raw, String defaultNamespace) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.contains(":")) {
            return TipId.tryParse(trimmed);
        }
        if (defaultNamespace != null && !defaultNamespace.isBlank()) {
            return TipId.tryParse(defaultNamespace + ":" + trimmed);
        }
        return Optional.empty();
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
}
