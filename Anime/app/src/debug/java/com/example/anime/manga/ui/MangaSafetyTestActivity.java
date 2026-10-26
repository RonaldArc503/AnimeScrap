package com.example.anime.manga.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;
import com.example.anime.R;
import com.example.anime.manga.adapters.*;
import com.example.anime.manga.models.MangaReadingPosition;
import java.util.Arrays;

/** Production reader components and fragment, isolated from personal reading/progress writes. */
public class MangaSafetyTestActivity extends AppCompatActivity {
    public RecyclerView vertical;
    public ViewPager2 horizontal;
    public MangaFragment manga;
    public ReaderPagePreloader preloader;
    public boolean restoring;
    private double offset;
    private boolean rtl;
    private final android.view.ViewTreeObserver.OnPreDrawListener restoreListener = () -> {
        ImageView image = pageImage();
        if (restoring && image != null && image.getDrawable() != null && image.getHeight() > 0) {
            int expected = Math.round((float)image.getWidth() * image.getDrawable().getIntrinsicHeight() / image.getDrawable().getIntrinsicWidth());
            if (Math.abs(expected - image.getHeight()) <= 2) {
                ((LinearLayoutManager)vertical.getLayoutManager()).scrollToPositionWithOffset(0,MangaReadingPosition.scrollOffset(offset,image.getHeight()));
                restoring = false; return false;
            }
        }
        return true;
    };
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        FrameLayout root=new FrameLayout(this);
        int rootId=saved==null?View.generateViewId():saved.getInt("qa_root_id");root.setId(rootId);setContentView(root);
        if(getIntent().getBooleanExtra("tab",false)) {
            manga=(MangaFragment)getSupportFragmentManager().findFragmentByTag("qa_manga");
            if(manga==null){manga=new MangaFragment();getSupportFragmentManager().beginTransaction().add(rootId,manga,"qa_manga").commitNow();}
            return;
        }
        java.util.List<String> pages=Arrays.asList("file:///android_asset/phase5-long.png","file:///android_asset/phase5-page-2.png","file:///android_asset/phase5-page-3.png");
        preloader=new ReaderPagePreloader(com.bumptech.glide.Glide.with(this));preloader.setPages(pages);preloader.onPageVisible(0);
        if(getIntent().getBooleanExtra("horizontal",false)) {
            rtl=getIntent().getBooleanExtra("rtl",false);horizontal=new ViewPager2(this);root.addView(horizontal);
            horizontal.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
            MangaReaderHorizontalAdapter adapter=new MangaReaderHorizontalAdapter(new MangaReaderHorizontalAdapter.OnHorizontalPageTapListener(){
                public void onLeftTap(){advance(ReaderNavigation.pageDeltaForTap(rtl,true));}
                public void onCenterTap(){}
                public void onRightTap(){advance(ReaderNavigation.pageDeltaForTap(rtl,false));}
            });
            horizontal.setAdapter(adapter);adapter.setPages(pages);
            horizontal.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback(){@Override public void onPageSelected(int position){preloader.onPageVisible(position);}});
        } else {
            vertical=new RecyclerView(this);root.addView(vertical);vertical.setItemAnimator(null);vertical.setLayoutManager(new LinearLayoutManager(this));
            MangaReaderVerticalAdapter adapter=new MangaReaderVerticalAdapter(()->{});vertical.setAdapter(adapter);adapter.setPages(pages);
            offset=saved==null?0:saved.getDouble("qa_offset",0);restoring=saved!=null&&offset>0;
            vertical.getViewTreeObserver().addOnPreDrawListener(restoreListener);
        }
    }
    public ImageView pageImage() {
        RecyclerView recycler=vertical!=null?vertical:horizontal!=null?(RecyclerView)horizontal.getChildAt(0):null;
        int page=horizontal==null?0:horizontal.getCurrentItem();
        RecyclerView.ViewHolder holder=recycler==null?null:recycler.findViewHolderForAdapterPosition(page);
        return holder==null?null:holder.itemView.findViewById(R.id.ivReaderPage);
    }
    public double captureOffset() {
        ImageView image=pageImage();View row=((LinearLayoutManager)vertical.getLayoutManager()).findViewByPosition(0);
        return image==null||row==null?0:MangaReadingPosition.offsetFromTop(row.getTop()+image.getTop(),image.getHeight(),vertical.getPaddingTop());
    }
    private void advance(int delta) { int target=horizontal.getCurrentItem()+delta;if(target>=0&&target<horizontal.getAdapter().getItemCount())horizontal.setCurrentItem(target,false); }
    @Override protected void onResume(){super.onResume();if(preloader!=null)preloader.setActive(true);}
    @Override protected void onPause(){if(preloader!=null)preloader.setActive(false);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle state){
        state.putInt("qa_root_id",((android.view.ViewGroup)findViewById(android.R.id.content)).getChildAt(0).getId());
        if(vertical!=null)state.putDouble("qa_offset",captureOffset());super.onSaveInstanceState(state);
    }
    @Override protected void onDestroy(){
        if(preloader!=null)preloader.close();
        if(vertical!=null){vertical.getViewTreeObserver().removeOnPreDrawListener(restoreListener);vertical.setAdapter(null);}
        if(horizontal!=null)horizontal.setAdapter(null);super.onDestroy();
    }
}
