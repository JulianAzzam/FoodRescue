import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DonationDeadlineSchedulerTest {
    @Test
    @Timeout(15)
    void retriesAfterAFailedSweepAndStopsOnShutdown() throws Exception {
        AtomicInteger sweeps = new AtomicInteger();
        CountDownLatch successfulSweep = new CountDownLatch(1);
        var dispatcher = new RequestDispatcher() {
            @Override
            void refreshDonationDeadlines() {
                if (sweeps.incrementAndGet() == 1) {
                    throw new IllegalStateException("Simulated transient failure");
                }
                successfulSweep.countDown();
            }
        };

        try (var server = new FoodRescueServer("localhost", 0, dispatcher, Duration.ofMillis(25))) {
            server.listen();
            assertTrue(successfulSweep.await(5, TimeUnit.SECONDS));
            server.shutdown();
            int countAtShutdown = sweeps.get();
            Thread.sleep(100);
            assertEquals(countAtShutdown, sweeps.get());
        }
    }
}
