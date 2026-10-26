package com.example.anime.manga.ui;
import org.junit.Test;
import static org.junit.Assert.*;
public class ReaderPreloadPolicyTest {
    @Test public void onlyOneAdjacentLogicalPageIsSelectedInEitherDirection() {
        assertEquals(1,ReaderPreloadPolicy.nextIndex(220,0,1));assertEquals(99,ReaderPreloadPolicy.nextIndex(220,100,-1));
        assertEquals(-1,ReaderPreloadPolicy.nextIndex(220,219,1));assertEquals(-1,ReaderPreloadPolicy.nextIndex(220,0,-1));
    }
    @Test public void emptyOrInvalidCatalogCannotPreload() {
        assertEquals(-1,ReaderPreloadPolicy.nextIndex(0,0,1));assertEquals(-1,ReaderPreloadPolicy.nextIndex(10,-1,1));assertEquals(-1,ReaderPreloadPolicy.nextIndex(10,10,1));
    }
}
