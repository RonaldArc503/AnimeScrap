package com.example.anime.player;
import org.junit.Test;
import java.lang.reflect.Proxy;
import static org.junit.Assert.*;
public class EpisodeWebMonitorGenerationTest {
    @Test public void stoppingPresentationDoesNotInvalidateTheFinalSnapshotOfTheSameEpisode() {
        EpisodeWebTimingCoordinator.Callback callback=(EpisodeWebTimingCoordinator.Callback)Proxy.newProxyInstance(
                EpisodeWebTimingCoordinator.Callback.class.getClassLoader(),new Class<?>[]{EpisodeWebTimingCoordinator.Callback.class},(p,m,a)->m.getReturnType()==boolean.class?false:null);
        EpisodeWebTimingCoordinator timing=new EpisodeWebTimingCoordinator(callback,new WebJsExecutionGate());
        long episode=timing.getGeneration();timing.stopAllMonitors();timing.release();assertEquals(episode,timing.getGeneration());
        timing.invalidateTiming();assertNotEquals(episode,timing.getGeneration());
    }
}
