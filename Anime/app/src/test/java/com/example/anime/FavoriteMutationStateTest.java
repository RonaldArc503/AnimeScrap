package com.example.anime;

import org.junit.Test;

import static org.junit.Assert.*;

public class FavoriteMutationStateTest {
    @Test public void removalIsVisibleBeforeRoomFinishesDeleting() {
        FavoriteMutationState state = new FavoriteMutationState();
        FavoriteMutationState.Mutation removal = state.begin("canon_anime", false);

        assertEquals(Boolean.FALSE, state.getPendingValue("canon_anime"));
        state.complete(removal);
        assertNull(state.getPendingValue("canon_anime"));
    }

    @Test public void rapidRemoveThenAddKeepsLatestChoiceWhenOldWriteFinishes() {
        FavoriteMutationState state = new FavoriteMutationState();
        FavoriteMutationState.Mutation removal = state.begin("canon_anime", false);
        FavoriteMutationState.Mutation addition = state.begin("canon_anime", true);

        state.complete(removal);
        assertEquals(Boolean.TRUE, state.getPendingValue("canon_anime"));
        state.complete(addition);
        assertNull(state.getPendingValue("canon_anime"));
    }

    @Test public void rapidAddThenRemoveDoesNotRestoreFilledHeart() {
        FavoriteMutationState state = new FavoriteMutationState();
        FavoriteMutationState.Mutation addition = state.begin("canon_anime", true);
        FavoriteMutationState.Mutation removal = state.begin("canon_anime", false);

        state.complete(addition);
        assertEquals(Boolean.FALSE, state.getPendingValue("canon_anime"));
        state.complete(removal);
        assertNull(state.getPendingValue("canon_anime"));
    }

    @Test public void completingOneAnimeDoesNotClearAnotherAnimesPendingChoice() {
        FavoriteMutationState state = new FavoriteMutationState();
        FavoriteMutationState.Mutation first = state.begin("canon_first", false);
        state.begin("canon_second", true);

        state.complete(first);
        assertNull(state.getPendingValue("canon_first"));
        assertEquals(Boolean.TRUE, state.getPendingValue("canon_second"));
    }

    @Test public void removeAddRemoveDoesNotLetFirstRemovalClearLatestRemoval() {
        FavoriteMutationState state = new FavoriteMutationState();
        FavoriteMutationState.Mutation first = state.begin("canon_anime", false);
        FavoriteMutationState.Mutation second = state.begin("canon_anime", true);
        FavoriteMutationState.Mutation latest = state.begin("canon_anime", false);

        state.complete(first);
        state.complete(second);
        assertEquals(Boolean.FALSE, state.getPendingValue("canon_anime"));
        state.complete(latest);
        assertNull(state.getPendingValue("canon_anime"));
    }
}
