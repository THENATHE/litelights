package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.PriorityBlockingQueue;
import org.junit.jupiter.api.Test;

/** The order far terrain's background threads take their work in (FarTask). */
class FarTaskTest {
    private static final class Named extends FarTask {
        final String name;

        Named(String name, int rank, double priority) {
            super(rank, priority);
            this.name = name;
        }

        @Override
        public void run() {
        }
    }

    private static List<String> drain(PriorityBlockingQueue<FarTask> queue) {
        List<String> order = new ArrayList<>();
        FarTask next;
        while ((next = queue.poll()) != null) {
            order.add(((Named) next).name);
        }
        return order;
    }

    @Test
    void everyMeshGoesBeforeAnyPrediction() {
        PriorityBlockingQueue<FarTask> queue = new PriorityBlockingQueue<>();
        queue.add(new Named("near prediction", FarTask.PREDICTIONS, -1.0));
        queue.add(new Named("far mesh", FarTask.MESHES, 1.0e15));
        queue.add(new Named("near mesh", FarTask.MESHES, 2.0));
        assertEquals(List.of("near mesh", "far mesh", "near prediction"), drain(queue));
    }

    @Test
    void predictionsGoNearestFirstHoweverCloseTheirPriorities() {
        double reach = 16_384.0;
        PriorityBlockingQueue<FarTask> queue = new PriorityBlockingQueue<>();
        // One stage and level, a block apart at 16 km: their priorities differ by about 3 x 10^-5.
        queue.add(new Named("one block further", FarTask.PREDICTIONS, FillPlan.priority(2, 3, 9_001.0, reach)));
        queue.add(new Named("nearest", FarTask.PREDICTIONS, FillPlan.priority(2, 3, 9_000.0, reach)));
        queue.add(new Named("next stage", FarTask.PREDICTIONS, FillPlan.priority(3, 3, 10.0, reach)));
        assertEquals(List.of("nearest", "one block further", "next stage"), drain(queue));
    }
}
