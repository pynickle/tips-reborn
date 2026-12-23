package com.euphony.tips_reborn.model;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

public record ScreenTarget(
        boolean isDefaultScreen,
        Set<String> semanticIds,
        Set<String> classHierarchyNames
) {
    public ScreenTarget {
        semanticIds = ConditionContext.freezeClean(semanticIds);
        classHierarchyNames = ConditionContext.freezeClean(classHierarchyNames);
    }

    public static ScreenTarget of(boolean isDefaultScreen, Collection<String> semanticIds, Collection<String> classHierarchyNames) {
        return new ScreenTarget(
                isDefaultScreen,
                ConditionContext.freezeClean(semanticIds),
                ConditionContext.freezeClean(classHierarchyNames)
        );
    }

    public static ScreenTarget fromClass(Class<?> screenClass, boolean isDefaultScreen, Collection<String> semanticIds) {
        return new ScreenTarget(
                isDefaultScreen,
                ConditionContext.freezeClean(semanticIds),
                collectClassHierarchyNames(screenClass)
        );
    }

    public static Set<String> collectClassHierarchyNames(Class<?> screenClass) {
        Set<String> names = new LinkedHashSet<>();
        Class<?> current = screenClass;
        while (current != null && current != Object.class) {
            String simple = current.getSimpleName();
            if (!simple.isEmpty()) {
                names.add(simple);
            }
            names.add(current.getName());
            String canonical = current.getCanonicalName();
            if (canonical != null && !canonical.isEmpty()) {
                names.add(canonical);
            }
            current = current.getSuperclass();
        }
        return ConditionContext.freezeClean(names);
    }
}
