package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.CyclePolicy;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

public final class TipBagScheduler {
    private static final int MAX_HISTORY_SIZE = 64;
    private static final int MAX_CONTEXT_BAGS = 32;
    private static final double BASE_DYNAMIC_MS = 2000.0;
    private static final double MS_PER_WORD = 300.0;
    private static final double MS_PER_CJK_CHAR = 220.0;

    private final Random random;
    private final Map<Set<TipId>, List<TipId>> contextBags = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Set<TipId>, List<TipId>> eldest) {
            return size() > MAX_CONTEXT_BAGS;
        }
    };
    private final Deque<TipId> history = new ArrayDeque<>();
    private final Deque<TipId> forwardStack = new ArrayDeque<>();

    private TipDefinition currentTip;
    private long elapsedMs;
    private long currentDurationMs = TipsRebornConfig.DEFAULT_CYCLE_TIME_MS;
    private boolean userPaused;
    private boolean hovered;

    // Hot-path caches to avoid per-frame LinkedHashMap / duration recomputation
    private List<TipDefinition> lastEligibleRef;
    private int lastEligibleSize = -1;
    private Map<TipId, TipDefinition> lastEligibleById;

    private TipId cachedDurationTipId;
    private Integer cachedDurationTipOverride;
    private CyclePolicy cachedDurationPolicy;
    private int cachedDurationDefaultMs;
    private int cachedDurationMinMs;
    private int cachedDurationMaxMs;
    private float cachedDurationSpeedMult;

    public TipBagScheduler() {
        this(new Random());
    }

    public TipBagScheduler(Random random) {
        this.random = Objects.requireNonNull(random, "random");
    }

    public TipDefinition getCurrentTip() {
        return currentTip;
    }

    public long getElapsedMs() {
        return elapsedMs;
    }

    public long getCurrentDurationMs() {
        return currentDurationMs;
    }

    public float getProgress() {
        if (currentDurationMs <= 0) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, (float) elapsedMs / (float) currentDurationMs));
    }

    public boolean isPaused() {
        return userPaused;
    }

    public void setPaused(boolean paused) {
        this.userPaused = paused;
    }

    public boolean togglePaused() {
        this.userPaused = !this.userPaused;
        return this.userPaused;
    }

    public boolean isHovered() {
        return hovered;
    }

    public void setHovered(boolean hovered) {
        this.hovered = hovered;
    }

    public boolean isEffectivelyPaused() {
        return userPaused || hovered;
    }

    public boolean canGoPrevious() {
        return !history.isEmpty();
    }

    public void reset() {
        contextBags.clear();
        history.clear();
        forwardStack.clear();
        currentTip = null;
        elapsedMs = 0L;
        currentDurationMs = TipsRebornConfig.DEFAULT_CYCLE_TIME_MS;
        lastEligibleRef = null;
        lastEligibleSize = -1;
        lastEligibleById = null;
        cachedDurationTipId = null;
    }

    public TipDefinition syncEligible(List<TipDefinition> eligible) {
        if (eligible == null || eligible.isEmpty()) {
            currentTip = null;
            elapsedMs = 0L;
            lastEligibleRef = null;
            lastEligibleSize = -1;
            lastEligibleById = null;
            cachedDurationTipId = null;
            return null;
        }
        if (eligible == lastEligibleRef
                && eligible.size() == lastEligibleSize
                && currentTip != null
                && lastEligibleById != null
                && lastEligibleById.containsKey(currentTip.id())) {
            return currentTip;
        }
        Map<TipId, TipDefinition> eligibleById = indexById(eligible);
        lastEligibleRef = eligible;
        lastEligibleSize = eligible.size();
        lastEligibleById = eligibleById;
        if (currentTip != null && eligibleById.containsKey(currentTip.id())) {
            currentTip = eligibleById.get(currentTip.id());
            return currentTip;
        }

        TipId avoidId = currentTip != null ? currentTip.id() : null;
        TipDefinition drawn = drawFromBag(eligible, eligibleById, avoidId);
        currentTip = drawn;
        elapsedMs = 0L;
        cachedDurationTipId = null;
        return currentTip;
    }

    public TipDefinition tick(
            long deltaMs,
            List<TipDefinition> eligible,
            Function<TipDefinition, String> plainTextResolver,
            TipsRebornConfig config
    ) {
        TipId previousId = currentTip != null ? currentTip.id() : null;
        TipDefinition synced = syncEligible(eligible);
        if (synced == null) {
            return null;
        }

        boolean switched = !synced.id().equals(previousId);
        updateCachedDuration(synced, plainTextResolver, config);
        if (switched) {
            return synced;
        }

        if (!isEffectivelyPaused() && deltaMs > 0) {
            elapsedMs += deltaMs;
            if (elapsedMs >= currentDurationMs) {
                TipDefinition advanced = next(eligible);
                if (advanced != null) {
                    updateCachedDuration(advanced, plainTextResolver, config);
                }
                return advanced;
            }
        }
        return currentTip;
    }

    public TipDefinition next(List<TipDefinition> eligible) {
        if (eligible == null || eligible.isEmpty()) {
            currentTip = null;
            elapsedMs = 0L;
            lastEligibleRef = null;
            lastEligibleSize = -1;
            lastEligibleById = null;
            cachedDurationTipId = null;
            return null;
        }
        Map<TipId, TipDefinition> eligibleById = getOrIndexEligible(eligible);
        TipId previousId = currentTip != null ? currentTip.id() : null;

        if (previousId != null) {
            pushHistory(previousId);
        }

        TipDefinition nextTip = popFirstEligible(forwardStack, eligibleById);
        if (nextTip == null) {
            nextTip = drawFromBag(eligible, eligibleById, previousId);
        }

        currentTip = nextTip;
        elapsedMs = 0L;
        cachedDurationTipId = null;
        return currentTip;
    }

    public TipDefinition previous(List<TipDefinition> eligible) {
        if (eligible == null || eligible.isEmpty()) {
            currentTip = null;
            elapsedMs = 0L;
            lastEligibleRef = null;
            lastEligibleSize = -1;
            lastEligibleById = null;
            cachedDurationTipId = null;
            return null;
        }
        Map<TipId, TipDefinition> eligibleById = getOrIndexEligible(eligible);
        TipDefinition prevTip = popFirstEligible(history, eligibleById);
        if (prevTip == null) {
            return syncEligible(eligible);
        }
        if (currentTip != null) {
            forwardStack.push(currentTip.id());
        }
        currentTip = prevTip;
        elapsedMs = 0L;
        cachedDurationTipId = null;
        return currentTip;
    }

    public static int computeDurationMs(TipDefinition tip, String plainText, TipsRebornConfig config) {
        if (tip != null && tip.cycleTimeMs() != null && tip.cycleTimeMs() > 0) {
            return tip.cycleTimeMs();
        }
        TipsRebornConfig cfg = config == null ? TipsRebornConfig.defaultSnapshot() : config;
        if (cfg.cycleMode == CyclePolicy.FIXED) {
            return cfg.defaultCycleTimeMs;
        }

        int words = 0;
        int cjkChars = 0;
        if (plainText != null && !plainText.isEmpty()) {
            boolean inLatinWord = false;
            int i = 0;
            while (i < plainText.length()) {
                int cp = plainText.codePointAt(i);
                i += Character.charCount(cp);

                if (isCjkCodePoint(cp)) {
                    cjkChars++;
                    if (inLatinWord) {
                        inLatinWord = false;
                    }
                } else if (Character.isLetterOrDigit(cp)) {
                    if (!inLatinWord) {
                        words++;
                        inLatinWord = true;
                    }
                } else if (Character.isWhitespace(cp) || cp != '\'' && cp != '-') {
                    inLatinWord = false;
                }
            }
        }

        double baseMs = BASE_DYNAMIC_MS + (words * MS_PER_WORD) + (cjkChars * MS_PER_CJK_CHAR);
        float multiplier = (Float.isFinite(cfg.readingSpeedMultiplier) && cfg.readingSpeedMultiplier > 0.0f)
                ? cfg.readingSpeedMultiplier
                : TipsRebornConfig.DEFAULT_READING_SPEED_MULTIPLIER;
        long scaled = Math.round(baseMs * multiplier);
        int min = Math.max(TipsRebornConfig.MIN_CYCLE_TIME_MS, cfg.minCycleTimeMs);
        int max = Math.max(min, cfg.maxCycleTimeMs);
        return (int) Math.max(min, Math.min(max, scaled));
    }

    private static boolean isCjkCodePoint(int cp) {
        Character.UnicodeScript script = Character.UnicodeScript.of(cp);
        return script == Character.UnicodeScript.HAN
                || script == Character.UnicodeScript.HIRAGANA
                || script == Character.UnicodeScript.KATAKANA
                || script == Character.UnicodeScript.HANGUL;
    }

    private void updateCachedDuration(
            TipDefinition tip,
            Function<TipDefinition, String> plainTextResolver,
            TipsRebornConfig config
    ) {
        TipsRebornConfig cfg = config == null ? TipsRebornConfig.defaultSnapshot() : config;
        TipId tipId = tip.id();
        Integer tipOverride = tip.cycleTimeMs();
        if (tipId.equals(cachedDurationTipId)
                && Objects.equals(tipOverride, cachedDurationTipOverride)
                && cfg.cycleMode == cachedDurationPolicy
                && cfg.defaultCycleTimeMs == cachedDurationDefaultMs
                && cfg.minCycleTimeMs == cachedDurationMinMs
                && cfg.maxCycleTimeMs == cachedDurationMaxMs
                && Float.compare(cfg.readingSpeedMultiplier, cachedDurationSpeedMult) == 0) {
            return;
        }
        currentDurationMs = resolveDuration(tip, plainTextResolver, cfg);
        cachedDurationTipId = tipId;
        cachedDurationTipOverride = tipOverride;
        cachedDurationPolicy = cfg.cycleMode;
        cachedDurationDefaultMs = cfg.defaultCycleTimeMs;
        cachedDurationMinMs = cfg.minCycleTimeMs;
        cachedDurationMaxMs = cfg.maxCycleTimeMs;
        cachedDurationSpeedMult = cfg.readingSpeedMultiplier;
    }

    private static long resolveDuration(
            TipDefinition tip,
            Function<TipDefinition, String> plainTextResolver,
            TipsRebornConfig config
    ) {
        if (tip != null && tip.cycleTimeMs() != null && tip.cycleTimeMs() > 0) {
            return tip.cycleTimeMs();
        }
        TipsRebornConfig cfg = config == null ? TipsRebornConfig.defaultSnapshot() : config;
        if (cfg.cycleMode == CyclePolicy.FIXED) {
            return cfg.defaultCycleTimeMs;
        }
        String plainText = plainTextResolver != null ? plainTextResolver.apply(tip) : "";
        return computeDurationMs(tip, plainText, cfg);
    }

    private Map<TipId, TipDefinition> getOrIndexEligible(List<TipDefinition> eligible) {
        if (eligible == lastEligibleRef && eligible.size() == lastEligibleSize && lastEligibleById != null) {
            return lastEligibleById;
        }
        Map<TipId, TipDefinition> indexed = indexById(eligible);
        lastEligibleRef = eligible;
        lastEligibleSize = eligible.size();
        lastEligibleById = indexed;
        return indexed;
    }

    private void pushHistory(TipId id) {
        if (!history.isEmpty() && history.peek().equals(id)) {
            return;
        }
        history.push(id);
        while (history.size() > MAX_HISTORY_SIZE) {
            history.removeLast();
        }
    }

    private static TipDefinition popFirstEligible(Deque<TipId> stack, Map<TipId, TipDefinition> eligibleById) {
        while (!stack.isEmpty()) {
            TipId candidate = stack.pop();
            TipDefinition found = eligibleById.get(candidate);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private TipDefinition drawFromBag(
            List<TipDefinition> eligible,
            Map<TipId, TipDefinition> eligibleById,
            TipId avoidImmediateRepeat
    ) {
        Set<TipId> contextKey = Set.copyOf(eligibleById.keySet());
        List<TipId> bag = contextBags.computeIfAbsent(contextKey, ignored -> new ArrayList<>());

        boolean enforceAvoid = eligibleById.size() > 1;
        TipDefinition fromExisting = removeFirstEligibleFromBag(bag, eligibleById, avoidImmediateRepeat, enforceAvoid);
        if (fromExisting != null) {
            return fromExisting;
        }

        refillBag(bag, eligibleById, avoidImmediateRepeat);
        TipDefinition fromRefilled = removeFirstEligibleFromBag(bag, eligibleById, avoidImmediateRepeat, enforceAvoid);
        if (fromRefilled != null) {
            return fromRefilled;
        }
        return eligible.get(0);
    }

    private static TipDefinition removeFirstEligibleFromBag(
            List<TipId> bag,
            Map<TipId, TipDefinition> eligibleById,
            TipId avoidId,
            boolean enforceAvoid
    ) {
        Iterator<TipId> it = bag.iterator();
        while (it.hasNext()) {
            TipId candidate = it.next();
            TipDefinition found = eligibleById.get(candidate);
            if (found != null) {
                if (enforceAvoid && candidate.equals(avoidId)) {
                    continue;
                }
                it.remove();
                return found;
            }
        }
        return null;
    }

    private void refillBag(List<TipId> bag, Map<TipId, TipDefinition> eligibleById, TipId avoidFirstId) {
        bag.clear();
        List<TipDefinition> remaining = new ArrayList<>(eligibleById.values());
        if (remaining.isEmpty()) {
            return;
        }

        boolean shouldAvoidFirst = avoidFirstId != null && remaining.size() > 1;
        while (!remaining.isEmpty()) {
            TipDefinition picked = pickWeighted(remaining, shouldAvoidFirst ? avoidFirstId : null);
            shouldAvoidFirst = false;
            remaining.remove(picked);
            bag.add(picked.id());
        }
    }

    private TipDefinition pickWeighted(List<TipDefinition> candidates, TipId excludeId) {
        long totalWeight = 0L;
        for (TipDefinition candidate : candidates) {
            if (excludeId != null && candidate.id().equals(excludeId)) {
                continue;
            }
            totalWeight += Math.max(1, candidate.weight());
        }
        if (totalWeight <= 0L) {
            return candidates.get(0);
        }

        long roll = nextLongBounded(totalWeight);
        long cumulative = 0L;
        for (TipDefinition candidate : candidates) {
            if (excludeId != null && candidate.id().equals(excludeId)) {
                continue;
            }
            cumulative += Math.max(1, candidate.weight());
            if (roll < cumulative) {
                return candidate;
            }
        }
        return candidates.get(candidates.size() - 1);
    }

    private long nextLongBounded(long bound) {
        if (bound <= Integer.MAX_VALUE) {
            return random.nextInt((int) bound);
        }
        return Math.floorMod(random.nextLong(), bound);
    }

    private static Map<TipId, TipDefinition> indexById(List<TipDefinition> tips) {
        Map<TipId, TipDefinition> map = new LinkedHashMap<>();
        for (TipDefinition tip : tips) {
            if (tip != null) {
                map.put(tip.id(), tip);
            }
        }
        return map;
    }
}
