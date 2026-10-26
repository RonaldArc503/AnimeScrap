package com.example.anime.calendar;
import org.junit.Test;
import static org.junit.Assert.*;
public class CalendarPosterPreloadPolicyTest {
    @Test public void phoneAndTabletBatchesFitTheEstimatedBitmapBudget() {
        for(int[] size:new int[][]{{336,504},{600,756},{1000,1000}}) {
            int count=CalendarPosterPreloadPolicy.count(size[0],size[1]);assertTrue(count<=12);assertTrue((long)count*size[0]*size[1]*4<=CalendarPosterPreloadPolicy.BITMAP_BUDGET_BYTES);
        }
    }
    @Test public void oversizedOrInvalidPosterDoesNotTriggerSpeculativeDecode() {
        assertEquals(0,CalendarPosterPreloadPolicy.count(0,504));assertEquals(0,CalendarPosterPreloadPolicy.count(2000,2000));assertEquals(12,CalendarPosterPreloadPolicy.count(100,100));
    }
}
