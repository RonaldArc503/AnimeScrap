package com.example.anime.auth;

import org.junit.Test;
import static org.junit.Assert.*;

public class UsernamePolicyTest {
    @Test public void acceptsOnlyAsciiLettersAndNumbersWithinLimit() {
        assertTrue(UsernamePolicy.isValid("Anime123"));
        assertTrue(UsernamePolicy.isValid("a"));
        assertTrue(UsernamePolicy.isValid("123"));
        assertTrue(UsernamePolicy.isValid("a".repeat(20)));
        for (String invalid : new String[] {"", "anime-user", "anime_user", "anime.user", "a@b",
                "anime user", " anime", "anime ", "anime\n", "José", "アニメ", "😀", "a".repeat(21)}) {
            assertFalse(invalid, UsernamePolicy.isValid(invalid));
        }
        assertFalse(UsernamePolicy.isValid(null));
    }
}
