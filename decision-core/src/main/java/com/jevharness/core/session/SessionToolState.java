package com.jevharness.core.session;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks monotonic (grow-only) active tool sets per session to preserve
 * provider prompt prefix caching across turns.
 */
public final class SessionToolState {

    private final ConcurrentHashMap<String, Set<String>> activeBySession = new ConcurrentHashMap<>();

    public Set<String> getActiveTools(String sessionId) {
        Set<String> tools = activeBySession.get(sessionId);
        return tools == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(tools));
    }

    public Set<String> recordSelected(String sessionId, Set<String> selectedToolNames) {
        Set<String> updated = activeBySession.compute(sessionId, (id, existing) -> {
            Set<String> merged = existing == null ? new LinkedHashSet<>() : new LinkedHashSet<>(existing);
            merged.addAll(selectedToolNames);
            return merged;
        });
        return Collections.unmodifiableSet(new LinkedHashSet<>(updated));
    }

    public void clearSession(String sessionId) {
        activeBySession.remove(sessionId);
    }
}
