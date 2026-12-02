package com.example.anime;

import java.util.concurrent.ConcurrentHashMap;

/** Keeps the latest local choice visible while the Room write is queued. */
final class FavoriteMutationState {
    private final ConcurrentHashMap<String, Mutation> pending = new ConcurrentHashMap<>();

    static final class Mutation {
        final String key;
        final boolean favorite;

        Mutation(String key, boolean favorite) {
            this.key = key;
            this.favorite = favorite;
        }
    }

    Mutation begin(String key, boolean favorite) {
        Mutation mutation = new Mutation(key, favorite);
        pending.put(key, mutation);
        return mutation;
    }

    Boolean getPendingValue(String key) {
        Mutation mutation = pending.get(key);
        return mutation == null ? null : mutation.favorite;
    }

    void complete(Mutation mutation) {
        // An older write must not clear a newer tap on the same anime.
        pending.remove(mutation.key, mutation);
    }

    void clear() {
        pending.clear();
    }
}
