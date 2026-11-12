package com.example.anime.auth;

import org.junit.Test;
import static org.junit.Assert.*;

public class UsernameEditStateTest {
    @Test public void editingImmediatelyDisablesSaveUntilTheCurrentNameIsChecked() {
        UsernameEditState state = new UsernameEditState();
        int first = state.edit("Anime123"); assertFalse(state.canUpdate());
        assertTrue(state.checked(first, true)); assertTrue(state.canUpdate());
        state.edit("NewName"); assertFalse(state.canUpdate());
    }
    @Test public void slowAvailableOrTakenResponsesNeverAffectNewerInput() {
        UsernameEditState state = new UsernameEditState();
        int old = state.edit("OldName"), current = state.edit("NewName");
        assertFalse(state.checked(old, true)); assertFalse(state.canUpdate());
        assertTrue(state.checked(current, true)); assertTrue(state.canUpdate());
        assertFalse(state.checked(old, false)); assertTrue(state.canUpdate());
    }
    @Test public void invalidTakenAndDismissedNamesCannotBeSaved() {
        UsernameEditState state = new UsernameEditState();
        int invalid = state.edit("bad name"); state.checked(invalid, true); assertFalse(state.canUpdate());
        int taken = state.edit("TakenName"); state.checked(taken, false); assertFalse(state.canUpdate());
        int valid = state.edit("NewName"); state.checked(valid, true); assertTrue(state.canUpdate());
        state.edit(""); assertFalse(state.checked(valid, true)); assertFalse(state.canUpdate());
    }
}
