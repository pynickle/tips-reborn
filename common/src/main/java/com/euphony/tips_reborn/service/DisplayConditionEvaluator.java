package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.api.CustomConditionEvaluator;
import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.model.DisplayConditionSet;
import com.euphony.tips_reborn.model.RuleGroup;
import com.euphony.tips_reborn.model.ScreenTarget;
import com.google.gson.JsonElement;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public final class DisplayConditionEvaluator {
    public static final String DEFAULT_SCREENS_TOKEN = "tips_reborn:default";
    private static final int MAX_REGEX_CACHE_SIZE = 512;

    private final ConcurrentHashMap<String, Optional<Pattern>> regexCache = new ConcurrentHashMap<>();

    public boolean evaluate(DisplayConditionSet conditions, ConditionContext context) {
        return evaluate(conditions, context, Map.of());
    }

    public boolean evaluate(
            DisplayConditionSet conditions,
            ConditionContext context,
            Map<String, CustomConditionEvaluator> customEvaluators
    ) {
        DisplayConditionSet cond = conditions == null ? DisplayConditionSet.EMPTY : conditions;
        ConditionContext ctx = context == null ? ConditionContext.EMPTY : context;

        if (cond.inWorld() != null && cond.inWorld() != ctx.inWorld()) {
            return false;
        }

        if (!evaluateScreens(cond.screens(), ctx.screenTarget())) {
            return false;
        }

        if (!cond.modLoaded().isEmpty() && !evaluateRuleGroup(cond.modLoaded(), rule -> matchesSimpleOrRegexSet(rule, ctx.loadedModIds()))) {
            return false;
        }

        if (!cond.gameMode().isEmpty()) {
            if (!ctx.inWorld() || ctx.gameMode() == null) {
                return false;
            }
            String mode = ctx.gameMode();
            if (!evaluateRuleGroup(cond.gameMode(), rule -> rule.equalsIgnoreCase(mode))) {
                return false;
            }
        }

        if (!cond.biomes().isEmpty()) {
            if (!ctx.inWorld()) {
                return false;
            }
            if (!evaluateRuleGroup(cond.biomes(), rule -> matchesTaggedResource(rule, ctx.biomeId(), ctx.biomeTags()))) {
                return false;
            }
        }

        if (!cond.dimensions().isEmpty()) {
            if (!ctx.inWorld()) {
                return false;
            }
            if (!evaluateRuleGroup(cond.dimensions(), rule -> matchesDimension(rule, ctx))) {
                return false;
            }
        }

        if (!cond.advancements().isEmpty()) {
            if (!ctx.inWorld()) {
                return false;
            }
            if (!evaluateRuleGroup(cond.advancements(), rule -> matchesResourceSet(rule, ctx.completedAdvancements()))) {
                return false;
            }
        }

        if (!cond.customConditions().isEmpty()) {
            Map<String, CustomConditionEvaluator> evaluators = customEvaluators == null ? Map.of() : customEvaluators;
            for (Map.Entry<String, JsonElement> entry : cond.customConditions().entrySet()) {
                CustomConditionEvaluator evaluator = evaluators.get(entry.getKey());
                if (evaluator == null || !evaluator.test(entry.getValue(), ctx)) {
                    return false;
                }
            }
        }

        return true;
    }

    public boolean matchesScreenRule(String rule, ScreenTarget target) {
        if (rule == null || rule.isBlank() || target == null) {
            return false;
        }
        String trimmed = rule.trim();
        if (DEFAULT_SCREENS_TOKEN.equalsIgnoreCase(trimmed)) {
            return target.isDefaultScreen();
        }
        if (trimmed.startsWith("~")) {
            Optional<Pattern> pattern = compileRegex(trimmed.substring(1));
            if (pattern.isEmpty()) {
                return false;
            }
            Pattern compiled = pattern.get();
            for (String semantic : target.semanticIds()) {
                if (compiled.matcher(semantic).find()) {
                    return true;
                }
            }
            for (String className : target.classHierarchyNames()) {
                if (compiled.matcher(className).find()) {
                    return true;
                }
            }
            return false;
        }
        for (String semantic : target.semanticIds()) {
            if (semantic.equalsIgnoreCase(trimmed)) {
                return true;
            }
        }
        for (String className : target.classHierarchyNames()) {
            if (className.equalsIgnoreCase(trimmed)) {
                return true;
            }
        }
        return false;
    }

    private boolean evaluateScreens(RuleGroup screens, ScreenTarget target) {
        if (screens.isEmpty()) {
            return target == null || target.isDefaultScreen();
        }
        if (screens.anyOf().isEmpty() && screens.allOf().isEmpty()) {
            if (target == null) {
                return true;
            }
            if (!target.isDefaultScreen()) {
                return false;
            }
            return evaluateRuleGroup(screens, rule -> matchesScreenRule(rule, target));
        }
        if (target == null) {
            return evaluateRuleGroup(screens, rule -> false);
        }
        return evaluateRuleGroup(screens, rule -> matchesScreenRule(rule, target));
    }

    private static boolean evaluateRuleGroup(RuleGroup group, Predicate<String> matcher) {
        if (group == null || group.isEmpty()) {
            return true;
        }
        if (!group.anyOf().isEmpty()) {
            boolean matchedAny = false;
            for (String rule : group.anyOf()) {
                if (matcher.test(rule)) {
                    matchedAny = true;
                    break;
                }
            }
            if (!matchedAny) {
                return false;
            }
        }
        if (!group.allOf().isEmpty()) {
            for (String rule : group.allOf()) {
                if (!matcher.test(rule)) {
                    return false;
                }
            }
        }
        if (!group.noneOf().isEmpty()) {
            for (String rule : group.noneOf()) {
                if (matcher.test(rule)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean matchesSimpleOrRegexSet(String rule, Set<String> values) {
        if (rule == null || rule.isBlank() || values == null || values.isEmpty()) {
            return false;
        }
        String trimmed = rule.trim();
        if (trimmed.startsWith("~")) {
            Optional<Pattern> pattern = compileRegex(trimmed.substring(1));
            if (pattern.isEmpty()) {
                return false;
            }
            Pattern compiled = pattern.get();
            for (String value : values) {
                if (compiled.matcher(value).find()) {
                    return true;
                }
            }
            return false;
        }
        for (String value : values) {
            if (value.equalsIgnoreCase(trimmed)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesDimension(String rule, ConditionContext ctx) {
        if (rule == null || rule.isBlank()) {
            return false;
        }
        String trimmed = rule.trim();
        if (trimmed.startsWith("#")) {
            return matchesTag(trimmed.substring(1), ctx.dimensionTags());
        }
        return matchesResourceId(trimmed, ctx.dimensionId())
                || matchesResourceId(trimmed, ctx.dimensionTypeId());
    }

    private boolean matchesTaggedResource(String rule, String resourceId, Set<String> tags) {
        if (rule == null || rule.isBlank()) {
            return false;
        }
        String trimmed = rule.trim();
        if (trimmed.startsWith("#")) {
            return matchesTag(trimmed.substring(1), tags);
        }
        return matchesResourceId(trimmed, resourceId);
    }

    private static boolean matchesTag(String tag, Set<String> tags) {
        if (tags == null || tags.isEmpty() || tag == null || tag.isEmpty()) {
            return false;
        }
        for (String presentTag : tags) {
            if (presentTag.equalsIgnoreCase(tag)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesResourceSet(String rule, Set<String> resourceIds) {
        if (rule == null || rule.isBlank() || resourceIds == null || resourceIds.isEmpty()) {
            return false;
        }
        String trimmed = rule.trim();
        if (trimmed.startsWith("~")) {
            Optional<Pattern> pattern = compileRegex(trimmed.substring(1));
            if (pattern.isEmpty()) {
                return false;
            }
            Pattern compiled = pattern.get();
            for (String id : resourceIds) {
                if (compiled.matcher(id).find()) {
                    return true;
                }
            }
            return false;
        }
        for (String id : resourceIds) {
            if (matchesResourceId(trimmed, id)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesResourceId(String rule, String resourceId) {
        if (resourceId == null || resourceId.isBlank()) {
            return false;
        }
        if (rule.startsWith("~")) {
            Optional<Pattern> pattern = compileRegex(rule.substring(1));
            return pattern.isPresent() && pattern.get().matcher(resourceId).find();
        }
        if (rule.indexOf(':') >= 0) {
            return resourceId.equalsIgnoreCase(rule);
        }
        int colon = resourceId.indexOf(':');
        String namespace = colon > 0 ? resourceId.substring(0, colon) : resourceId;
        return namespace.equalsIgnoreCase(rule);
    }

    private Optional<Pattern> compileRegex(String regex) {
        if (regex == null || regex.isEmpty()) {
            return Optional.empty();
        }
        if (regexCache.size() > MAX_REGEX_CACHE_SIZE) {
            regexCache.clear();
        }
        return regexCache.computeIfAbsent(regex, key -> {
            try {
                return Optional.of(Pattern.compile(key));
            } catch (PatternSyntaxException e) {
                return Optional.empty();
            }
        });
    }
}
