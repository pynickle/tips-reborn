package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.service.ScreenSnapshotStore.ScreenLayoutSnapshot;
import com.euphony.tips_reborn.service.ScreenSnapshotStore.WidgetBox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ScreenSnapshotStoreTest {

    @Test
    void resolvePrimaryTargetKeyPrefersSpecificSemanticIdsOverBroadLoadingGroup() {
        assertEquals(
                "minecraft:disconnected",
                ScreenSnapshotStore.resolvePrimaryTargetKey(
                        "net.minecraft.client.gui.screens.DisconnectedScreen",
                        true,
                        Set.of("minecraft:loading", "minecraft:disconnected")
                )
        );
        assertEquals(
                "minecraft:connecting",
                ScreenSnapshotStore.resolvePrimaryTargetKey(
                        "net.minecraft.client.gui.screens.ConnectScreen",
                        true,
                        Set.of("minecraft:loading", "minecraft:connecting")
                )
        );
        assertEquals(
                "minecraft:progress",
                ScreenSnapshotStore.resolvePrimaryTargetKey(
                        "net.minecraft.client.gui.screens.ProgressScreen",
                        true,
                        Set.of("minecraft:loading", "minecraft:progress")
                )
        );
        assertEquals(
                "minecraft:loading",
                ScreenSnapshotStore.resolvePrimaryTargetKey(
                        "net.minecraft.client.gui.screens.LevelLoadingScreen",
                        true,
                        Set.of("minecraft:loading")
                )
        );
        assertEquals(
                "minecraft:container",
                ScreenSnapshotStore.resolvePrimaryTargetKey(
                        "net.minecraft.client.gui.screens.inventory.InventoryScreen",
                        true,
                        Set.of("minecraft:inventory", "minecraft:container")
                )
        );
        assertEquals(
                "com.example.CustomBackpackScreen",
                ScreenSnapshotStore.resolvePrimaryTargetKey(
                        "com.example.CustomBackpackScreen",
                        false,
                        Set.of("minecraft:container")
                )
        );
    }

    @Test
    void detectsEmptyBorderlessFullWidthEditBoxCorrectly() {
        // InBedChatScreen inherits ChatScreen's EditBox(4, height - 12, width - 4, 12) with setBordered(false)
        assertTrue(ScreenSnapshotStore.isEmptyBorderlessFullWidthEditBox(false, "", 476, 12, 480));
        assertTrue(ScreenSnapshotStore.isEmptyBorderlessFullWidthEditBox(false, null, 384, 12, 480));

        // Once the player starts typing, it MUST be treated as an obstacle
        assertFalse(ScreenSnapshotStore.isEmptyBorderlessFullWidthEditBox(false, "hello", 476, 12, 480));
        // Bordered EditBoxes (search bars, anvil rename, etc.) are always obstacles
        assertFalse(ScreenSnapshotStore.isEmptyBorderlessFullWidthEditBox(true, "", 476, 12, 480));
        // Narrow or tall borderless EditBoxes are still obstacles
        assertFalse(ScreenSnapshotStore.isEmptyBorderlessFullWidthEditBox(false, "", 200, 12, 480));
        assertFalse(ScreenSnapshotStore.isEmptyBorderlessFullWidthEditBox(false, "", 476, 24, 480));
    }

    @Test
    void enforcesLruCapWhileRetainingBuiltInPresetsPinnedOverridesAndRecentCustomKeys() {
        ScreenSnapshotStore store = new ScreenSnapshotStore();
        List<WidgetBox> sampleWidgets = List.of(new WidgetBox(100, 100, 200, 20, "Button", false));
        Set<String> pinned = Set.of("com.example.PinnedModScreen");

        // Insert built-in presets and pinned override first (oldest entries)
        store.putLiveSnapshot("minecraft:pause", "Pause", 480, 270, sampleWidgets, false, pinned);
        store.putLiveSnapshot("minecraft:death", "Death", 480, 270, sampleWidgets, false, pinned);
        store.putLiveSnapshot("com.example.PinnedModScreen", "Pinned", 480, 270, sampleWidgets, true, pinned);

        // Insert 60 custom screens (exceeds MAX_LIVE_SNAPSHOTS = 40 and MAX_RECENT_CUSTOM_KEYS = 24)
        for (int i = 0; i < 60; i++) {
            store.putLiveSnapshot(
                    "com.example.Screen" + i,
                    "Screen " + i,
                    480,
                    270,
                    sampleWidgets,
                    true,
                    pinned
            );
        }

        assertEquals(ScreenSnapshotStore.MAX_LIVE_SNAPSHOTS, store.size());
        assertEquals(ScreenSnapshotStore.MAX_RECENT_CUSTOM_KEYS, store.getRecentCustomKeys().size());
        assertTrue(store.containsIgnoreCase("minecraft:pause"), "Built-in preset must be retained");
        assertTrue(store.containsIgnoreCase("minecraft:death"), "Built-in preset must be retained");
        assertTrue(store.containsIgnoreCase("com.example.PinnedModScreen"), "Pinned override must be retained");
        assertTrue(store.containsIgnoreCase("com.example.Screen59"), "Most recent custom screen must be retained");
        assertFalse(store.containsIgnoreCase("com.example.Screen0"), "Oldest unpinned custom screen should be pruned");
    }

    @Test
    void lookupAndRemovalAreCaseInsensitiveAndPreservePinnedSnapshots() {
        ScreenSnapshotStore store = new ScreenSnapshotStore();
        List<WidgetBox> boxes = List.of(new WidgetBox(10, 20, 80, 20, "Play", false));
        Set<String> pinned = Set.of("com.example.KeepPinned");

        store.putLiveSnapshot("com.example.MyScreen", "My Screen", 640, 360, boxes, true, pinned);
        store.putLiveSnapshot("com.example.KeepPinned", "Pinned", 640, 360, boxes, true, pinned);

        Optional<ScreenLayoutSnapshot> found = store.findIgnoreCase("COM.EXAMPLE.MYSCREEN");
        assertTrue(found.isPresent());
        assertEquals("My Screen", found.get().displayName());

        boolean changed = store.removeRecentCustomKeys(
                List.of("COM.EXAMPLE.MYSCREEN", "com.example.keeppinned"),
                pinned
        );
        assertTrue(changed);
        assertFalse(store.containsIgnoreCase("com.example.MyScreen"), "Unpinned removed key should be pruned from liveSnapshots");
        assertTrue(store.containsIgnoreCase("com.example.KeepPinned"), "Pinned key should remain in liveSnapshots");
        assertTrue(store.getRecentCustomKeys().isEmpty());
    }

    @Test
    void atomicJsonRoundTripPreservesSnapshotsAndRecentKeys(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("tips_reborn").resolve("screen_snapshots.json");
        ScreenSnapshotStore original = new ScreenSnapshotStore();
        List<WidgetBox> widgets = List.of(
                new WidgetBox(152, 52, 176, 166, "Chest", true),
                new WidgetBox(140, 200, 200, 20, "Done", false)
        );
        original.putLiveSnapshot("minecraft:container", "Chest", 480, 270, widgets, false, Set.of());
        original.putLiveSnapshot("com.example.ModGui", "Mod GUI", 480, 270, widgets, true, Set.of());

        original.saveToPath(file);
        assertTrue(Files.exists(file));
        assertFalse(Files.exists(file.resolveSibling("screen_snapshots.json.tmp")));

        ScreenSnapshotStore loaded = new ScreenSnapshotStore();
        loaded.loadFromPath(file, Set.of());

        assertEquals(2, loaded.size());
        assertEquals(List.of("com.example.ModGui"), loaded.getRecentCustomKeys());
        ScreenLayoutSnapshot snap = loaded.findIgnoreCase("minecraft:container").orElseThrow();
        assertEquals("Chest", snap.displayName());
        assertEquals(480, snap.screenWidth());
        assertEquals(270, snap.screenHeight());
        assertEquals(widgets, snap.widgets());
        assertTrue(snap.liveCaptured());
    }
}
