package com.example.anime.search;
import com.example.anime.models.AnimeItem;
import org.junit.Test;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;
import static org.junit.Assert.*;

public class SearchMetadataCoordinatorTest {
    private List<AnimeItem> items(int n) { List<AnimeItem> items = new ArrayList<>(); for (int i=0;i<n;i++) { AnimeItem item=new AnimeItem("Anime "+i,"","","https://animeav1.com/media/anime-"+i,0); item.setFuente("animeav1"); items.add(item); } return items; }
    private SearchMetadata facts(AnimeItem item) { SearchMetadata data=new SearchMetadata(); data.key=SearchMetadata.key(item); data.status=SearchMetadata.Status.FINISHED; return data; }
    @Test public void cachedFactsPublishWithoutNetworkAndNeverWaitForAllNetworkResults() throws Exception {
        CountDownLatch cachedPublished = new CountDownLatch(1), finish = new CountDownLatch(1), release = new CountDownLatch(1);
        SearchMetadataCoordinator.Loader loader = new SearchMetadataCoordinator.Loader() {
            public SearchMetadata cached(AnimeItem item) { return item.getTitulo().equals("Anime 0") ? facts(item) : null; }
            public SearchMetadata fetch(AnimeItem item,int timeout,BooleanSupplier current,Consumer<Runnable> cancel) throws Exception { assertTrue(release.await(3,TimeUnit.SECONDS)); return facts(item); }
        };
        try (SearchMetadataCoordinator coordinator = new SearchMetadataCoordinator(loader,Runnable::run)) {
            coordinator.start(items(2),2,null,()->true,update->{ if (!update.metadata.isEmpty()) cachedPublished.countDown(); if(update.done)finish.countDown(); });
            assertTrue(cachedPublished.await(3,TimeUnit.SECONDS)); assertEquals(1,finish.getCount()); release.countDown(); assertTrue(finish.await(3,TimeUnit.SECONDS));
        } finally { release.countDown(); }
    }
    @Test public void deadlineCancelsHttpAndLimitsConcurrencyToTwoForTheWholeBatch() throws Exception {
        AtomicInteger live=new AtomicInteger(),max=new AtomicInteger(),cancelled=new AtomicInteger(); CountDownLatch finish=new CountDownLatch(1);
        SearchMetadataCoordinator.Loader loader=new SearchMetadataCoordinator.Loader() {
            public SearchMetadata cached(AnimeItem item) { return null; }
            public SearchMetadata fetch(AnimeItem item,int timeout,BooleanSupplier current,Consumer<Runnable> cancel) throws Exception {
                int active=live.incrementAndGet(); max.accumulateAndGet(active,Math::max); CountDownLatch released=new CountDownLatch(1); cancel.accept(()->{cancelled.incrementAndGet();released.countDown();});
                try { released.await(3,TimeUnit.SECONDS); return facts(item); } finally { live.decrementAndGet(); }
            }
        };
        try(SearchMetadataCoordinator coordinator=new SearchMetadataCoordinator(loader,Runnable::run,150)) {
            coordinator.start(items(20),2,null,()->true,update->{if(update.done) {assertTrue(update.pending>0);finish.countDown();}});
            assertTrue(finish.await(3,TimeUnit.SECONDS));
        }
        assertEquals(2,max.get()); assertEquals(2,cancelled.get());
    }
    @Test public void staleViewCannotReceiveQueuedUpdatesAndErrorsRemainDistinct() throws Exception {
        BlockingQueue<Runnable> main=new LinkedBlockingQueue<>(); AtomicBoolean current=new AtomicBoolean(true); AtomicInteger callbacks=new AtomicInteger();
        SearchMetadataCoordinator.Loader loader=new SearchMetadataCoordinator.Loader() {
            public SearchMetadata cached(AnimeItem item) { return null; }
            public SearchMetadata fetch(AnimeItem item,int timeout,BooleanSupplier valid,Consumer<Runnable> cancel) { throw new IllegalStateException("offline"); }
        };
        try(SearchMetadataCoordinator coordinator=new SearchMetadataCoordinator(loader,main::add)) {
            coordinator.start(items(1),2,null,current::get,update->{callbacks.incrementAndGet();assertEquals(1,update.errors.size());assertTrue(update.metadata.isEmpty());});
            Runnable queued=main.poll(3,TimeUnit.SECONDS); assertNotNull(queued); current.set(false); queued.run(); assertEquals(0,callbacks.get());
        }
    }
}
