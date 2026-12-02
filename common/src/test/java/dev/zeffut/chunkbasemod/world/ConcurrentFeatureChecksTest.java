package dev.zeffut.chunkbasemod.world;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Exact checks run on several threads at once (map check workers, nearest searches, tooltip). The game's structure
 * templates cache some lookups lazily, without synchronisation: the first checks that touch a template must not
 * race on it. Each round uses a fresh, cold set of templates, so every round exercises the first use.
 */
class ConcurrentFeatureChecksTest {

    private static final long SEED = 8675309L;
    private static final int THREADS = 8;
    private static final int ROUNDS = 2;
    /** Jigsaw structures: their assembly reads the jigsaw blocks of many shared templates. */
    private static final List<FeatureKind> KINDS = List.of(FeatureKind.VILLAGE, FeatureKind.TRIAL_CHAMBERS, FeatureKind.ANCIENT_CITY,
        FeatureKind.PILLAGER_OUTPOST, FeatureKind.TRAIL_RUINS);

    private record Job(FeatureKind kind, FeatureRegion region) {
    }

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void concurrentExactChecksOnColdTemplatesGiveTheSameFeaturesAsOneThread() throws Exception {
        List<Job> jobs = new ArrayList<>();
        for (int rz = -2; rz < 2; rz++) {
            for (int rx = -2; rx < 2; rx++) {
                for (FeatureKind kind : KINDS) {
                    jobs.add(new Job(kind, new FeatureRegion(rx, rz)));
                }
            }
        }
        WorldModel sequential = WorldModel.create(SEED, Level.OVERWORLD, VanillaWorldgen.newTemplates());
        Map<Job, List<Feature>> expected = new LinkedHashMap<>();
        for (Job job : jobs) {
            expected.put(job, sequential.features(job.kind(), job.region()));
        }

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            for (int round = 0; round < ROUNDS; round++) {
                WorldModel model = WorldModel.create(SEED, Level.OVERWORLD, VanillaWorldgen.newTemplates());
                CyclicBarrier start = new CyclicBarrier(THREADS);
                List<Future<Map<Job, List<Feature>>>> results = new ArrayList<>();
                for (int t = 0; t < THREADS; t++) {
                    int offset = t;
                    results.add(pool.submit(() -> {
                        start.await();
                        // Every thread runs every job, each from another place in the list: the same templates are
                        // first touched by several threads at once.
                        Map<Job, List<Feature>> found = new LinkedHashMap<>();
                        for (int i = 0; i < jobs.size(); i++) {
                            Job job = jobs.get((i + offset * jobs.size() / THREADS) % jobs.size());
                            found.put(job, model.features(job.kind(), job.region()));
                        }
                        return found;
                    }));
                }
                for (Future<Map<Job, List<Feature>>> result : results) {
                    Map<Job, List<Feature>> found = result.get();
                    for (Job job : jobs) {
                        assertEquals(expected.get(job), found.get(job), "round " + round + ", " + job);
                    }
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
