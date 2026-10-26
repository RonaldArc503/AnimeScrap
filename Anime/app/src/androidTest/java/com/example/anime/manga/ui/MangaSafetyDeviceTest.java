package com.example.anime.manga.ui;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.SystemClock;
import android.view.View;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.R;
import com.example.anime.manga.models.MangaReadingPosition;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.allOf;
import androidx.test.espresso.action.*;

@RunWith(AndroidJUnit4.class)
public class MangaSafetyDeviceTest {
    private Intent fixture(){return new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(),MangaSafetyTestActivity.class);}
    @Test public void longPageKeepsItsFullAspectAndOffsetAcrossRecreationAndRotation() {
        try(ActivityScenario<MangaSafetyTestActivity> scenario=ActivityScenario.launch(fixture())) {
            ready(scenario);
            scenario.onActivity(a->{
                Bitmap bitmap=((BitmapDrawable)a.pageImage().getDrawable()).getBitmap();
                assertTrue(bitmap.getWidth()<=a.vertical.getWidth()+8);assertEquals(8d,(double)bitmap.getHeight()/bitmap.getWidth(),.02);
                int pixel=bitmap.getPixel(bitmap.getWidth()/2,bitmap.getHeight()-20);assertTrue(android.graphics.Color.blue(pixel)>180&&android.graphics.Color.red(pixel)<80);
                assertTrue(a.pageImage().getHeight()>a.vertical.getHeight()*3);
                ((LinearLayoutManager)a.vertical.getLayoutManager()).scrollToPositionWithOffset(0,MangaReadingPosition.scrollOffset(.55,a.pageImage().getHeight()));
            });SystemClock.sleep(300);
            scenario.onActivity(a->assertEquals(.55,a.captureOffset(),.01));scenario.recreate();ready(scenario);
            scenario.onActivity(a->assertEquals(.55,a.captureOffset(),.01));
            scenario.onActivity(a->a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));SystemClock.sleep(1500);ready(scenario);
            scenario.onActivity(a->{assertEquals(Configuration.ORIENTATION_LANDSCAPE,a.getResources().getConfiguration().orientation);assertEquals(.55,a.captureOffset(),.02);});
        }
    }
    @Test public void horizontalTapNavigationWorksForBothReadingDirectionsWithoutCropping() {
        for(boolean rtl:new boolean[]{false,true})try(ActivityScenario<MangaSafetyTestActivity> scenario=ActivityScenario.launch(fixture().putExtra("horizontal",true).putExtra("rtl",rtl))) {
            ready(scenario);scenario.onActivity(a->{Bitmap image=((BitmapDrawable)a.pageImage().getDrawable()).getBitmap();assertEquals(8d,(double)image.getHeight()/image.getWidth(),.02);});
            tap(rtl?.15f:.85f);SystemClock.sleep(400);scenario.onActivity(a->assertEquals(1,a.horizontal.getCurrentItem()));
            tap(rtl?.85f:.15f);SystemClock.sleep(400);scenario.onActivity(a->assertEquals(0,a.horizontal.getCurrentItem()));
        }
    }
    @Test public void hiddenMangaTabStopsShimmerImagesAndDefersLatePresentations() {
        try(ActivityScenario<MangaSafetyTestActivity> scenario=ActivityScenario.launch(fixture().putExtra("tab",true))) {
            AtomicReference<java.util.List<Integer>> before=new AtomicReference<>();
            scenario.onActivity(a->{a.getSupportFragmentManager().beginTransaction().hide(a.manga).commitNow();before.set(counts(a.manga.getView()));assertTrue(com.bumptech.glide.Glide.with(a.manga).isPaused());assertShimmersStopped(a.manga.getView());});
            SystemClock.sleep(3000);
            scenario.onActivity(a->{assertEquals(before.get(),counts(a.manga.getView()));assertShimmersStopped(a.manga.getView());a.getSupportFragmentManager().beginTransaction().show(a.manga).commitNow();assertFalse(com.bumptech.glide.Glide.with(a.manga).isPaused());});
        }
    }
    private static void assertShimmersStopped(View view){
        if(view instanceof com.facebook.shimmer.ShimmerFrameLayout)assertFalse(((com.facebook.shimmer.ShimmerFrameLayout)view).isShimmerStarted());
        if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++)assertShimmersStopped(group.getChildAt(i));}
    }
    private static java.util.List<Integer> counts(View view){
        java.util.List<Integer> result=new java.util.ArrayList<>();collect(view,result);return result;
    }
    private static void collect(View view,java.util.List<Integer> result){
        if(view instanceof androidx.recyclerview.widget.RecyclerView){androidx.recyclerview.widget.RecyclerView rv=(androidx.recyclerview.widget.RecyclerView)view;if(rv.getAdapter()!=null)result.add(rv.getAdapter().getItemCount());}
        if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++)collect(group.getChildAt(i),result);}
    }
    private void ready(ActivityScenario<MangaSafetyTestActivity> scenario){
        AtomicBoolean ready=new AtomicBoolean();long end=SystemClock.uptimeMillis()+15000;
        while(SystemClock.uptimeMillis()<end){scenario.onActivity(a->ready.set(!a.restoring&&a.pageImage()!=null&&a.pageImage().getDrawable() instanceof BitmapDrawable&&a.pageImage().getHeight()>0));if(ready.get())return;SystemClock.sleep(150);}
        fail("Fixture page did not decode");
    }
    private void tap(float fraction){
        onView(allOf(withId(R.id.ivReaderPage),isDisplayed())).perform(new GeneralClickAction(Tap.SINGLE,view->{int[] xy=new int[2];view.getLocationOnScreen(xy);return new float[]{xy[0]+view.getWidth()*fraction,xy[1]+view.getHeight()*.5f};},Press.FINGER));
    }
}
