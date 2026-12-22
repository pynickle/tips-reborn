package com.euphony.tips_reborn.model;

import java.util.Objects;
import java.util.Optional;

public record TipId(String namespace, String path) implements Comparable<TipId> {
    public TipId {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(path, "path");
        if (!isValidNamespace(namespace)) {
            throw new IllegalArgumentException("Invalid tip namespace: " + namespace);
        }
        if (!isValidPath(path)) {
            throw new IllegalArgumentException("Invalid tip path: " + path);
        }
    }

    public static TipId of(String namespace, String path) {
        return new TipId(namespace, path);
    }

    public static TipId parse(String raw) {
        Objects.requireNonNull(raw, "raw");
        int colon = raw.indexOf(':');
        if (colon <= 0 || colon >= raw.length() - 1) {
            throw new IllegalArgumentException("Invalid TipId (expected namespace:path): " + raw);
        }
        if (raw.indexOf(':', colon + 1) >= 0) {
            throw new IllegalArgumentException("Invalid TipId (multiple colons): " + raw);
        }
        return new TipId(raw.substring(0, colon), raw.substring(colon + 1));
    }

    public static Optional<TipId> tryParse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        int colon = raw.indexOf(':');
        if (colon <= 0 || colon >= raw.length() - 1 || raw.indexOf(':', colon + 1) >= 0) {
            return Optional.empty();
        }
        String ns = raw.substring(0, colon);
        String p = raw.substring(colon + 1);
        if (!isValidNamespace(ns) || !isValidPath(p)) {
            return Optional.empty();
        }
        return Optional.of(new TipId(ns, p));
    }

    public static boolean isValidNamespace(String namespace) {
        if (namespace == null || namespace.isEmpty()) {
            return false;
        }
        for (int i = 0; i < namespace.length(); i++) {
            char c = namespace.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '.' || c == '-')) {
                return false;
            }
        }
        return true;
    }

    public static boolean isValidPath(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '.' || c == '-' || c == '/' || c == '#')) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int compareTo(TipId other) {
        int nsCompare = this.namespace.compareTo(other.namespace);
        return nsCompare != 0 ? nsCompare : this.path.compareTo(other.path);
    }

    @Override
    public String toString() {
        return namespace + ":" + path;
    }
}
