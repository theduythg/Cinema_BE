package com.example.goldenticketnew.service.seat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class SeatRealtimeManagerTest {
    private final SeatRealtimeManager manager = new SeatRealtimeManager();

    @Test
    void concurrentRequestsOnlyOneUserHoldsTheSameGroup() throws Exception {
        int users = 12;
        ExecutorService workers = Executors.newFixedThreadPool(users);
        CyclicBarrier start = new CyclicBarrier(users);
        List<Future<Set<Integer>>> results = new ArrayList<>();
        List<Integer> seats = List.of(1, 2, 3);
        try {
            for (int userId = 1; userId <= users; userId++) {
                int holder = userId;
                results.add(workers.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return manager.holdSeats(1, seats, holder, null, 5, true);
                }));
            }

            List<Integer> winners = new ArrayList<>();
            for (int index = 0; index < results.size(); index++) {
                Set<Integer> conflicts = results.get(index).get(5, TimeUnit.SECONDS);
                if (conflicts.isEmpty()) {
                    winners.add(index + 1);
                } else {
                    assertThat(conflicts).containsExactlyInAnyOrderElementsOf(seats);
                }
            }
            assertThat(winners).hasSize(1);
            for (Integer seat : seats) {
                assertThat(manager.getHoldingUserId(1, seat)).isEqualTo(winners.get(0));
            }
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    void failedReplacementKeepsOldSelectionAndDoesNotAcquireFreeSeats() {
        assertThat(manager.holdSeats(1, List.of(1), 1, null, 5, true)).isEmpty();
        assertThat(manager.holdSeats(1, List.of(2), 2, "session", 5, false)).isEmpty();

        assertThat(manager.holdSeats(1, List.of(2, 3), 1, null, 5, true)).containsExactly(2);

        assertThat(manager.getHoldingUserId(1, 1)).isEqualTo(1);
        assertThat(manager.getHoldingUserId(1, 2)).isEqualTo(2);
        assertThat(manager.getHoldingUserId(1, 3)).isNull();
    }
}
