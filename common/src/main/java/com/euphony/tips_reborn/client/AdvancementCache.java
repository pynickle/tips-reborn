package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.model.ConditionContext;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Maintains an immutable snapshot of completed client advancement IDs,
 * rebuilt only when {@link net.minecraft.client.multiplayer.ClientAdvancements}
 * updates or when the client disconnects.
 */
public final class AdvancementCache {
    private static volatile Set<String> completed = Set.of();
    private static final AtomicLong VERSION = new AtomicLong(1L);

    private AdvancementCache() {
    }

    public static long getVersion() {
        return VERSION.get();
    }

    public static Set<String> getCompleted() {
        return completed;
    }

    public static void rebuildFrom(Map<AdvancementHolder, AdvancementProgress> progressMap) {
        if (progressMap == null || progressMap.isEmpty()) {
            completed = Set.of();
            VERSION.incrementAndGet();
            return;
        }
        Set<String> next = new LinkedHashSet<>();
        for (Map.Entry<AdvancementHolder, AdvancementProgress> entry : progressMap.entrySet()) {
            AdvancementHolder holder = entry.getKey();
            AdvancementProgress progress = entry.getValue();
            if (holder != null && progress != null && progress.isDone()) {
                next.add(holder.id().toString());
            }
        }
        completed = ConditionContext.freezeClean(next);
        VERSION.incrementAndGet();
    }

    public static void clear() {
        completed = Set.of();
        VERSION.incrementAndGet();
    }
}
