package com.euphony.tips_reborn.client;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Maintains an immutable snapshot of completed client advancement IDs,
 * rebuilt only when {@link net.minecraft.client.multiplayer.ClientAdvancements}
 * updates or when the client disconnects.
 */
public final class AdvancementCache {
    private static volatile Set<String> completed = Set.of();

    private AdvancementCache() {
    }

    public static Set<String> getCompleted() {
        return completed;
    }

    public static void rebuildFrom(Map<AdvancementHolder, AdvancementProgress> progressMap) {
        if (progressMap == null || progressMap.isEmpty()) {
            completed = Set.of();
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
        completed = next.isEmpty() ? Set.of() : Collections.unmodifiableSet(next);
    }

    public static void clear() {
        completed = Set.of();
    }
}
