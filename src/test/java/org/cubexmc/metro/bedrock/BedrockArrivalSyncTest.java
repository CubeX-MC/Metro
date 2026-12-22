package org.cubexmc.metro.bedrock;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.cubexmc.metro.Metro;
import org.cubexmc.scheduler.CubexScheduler;
import org.cubexmc.scheduler.CubexTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BedrockArrivalSyncTest {

    private Metro plugin;
    private CubexScheduler nativeScheduler;

    @BeforeEach
    void setUp() {
        plugin = mock(Metro.class);
        nativeScheduler = mock(CubexScheduler.class);
        when(plugin.getTaskScheduler$Metro()).thenReturn(nativeScheduler);
    }

    @Test
    void tickShouldResendZeroVelocityWhilePassengerMounted() {
        BedrockArrivalSync sync = new BedrockArrivalSync();
        Player passenger = mock(Player.class);
        Minecart minecart = stationaryCart(passenger);
        Runnable tick = captureScheduledTick(sync, passenger, minecart);

        tick.run();

        verify(minecart).setVelocity(argThat(v -> v.getX() == 0 && v.getY() == 0 && v.getZ() == 0));
    }

    @Test
    void tickShouldCancelTaskWhenCartIsDead() {
        BedrockArrivalSync sync = new BedrockArrivalSync();
        Player passenger = mock(Player.class);
        Minecart minecart = stationaryCart(passenger);
        CubexTask scheduledHandle = mock(CubexTask.class);

        try (var capture = captureTimer(minecart, scheduledHandle)) {
            sync.start(plugin, passenger, minecart);
            when(minecart.isDead()).thenReturn(true);
            capture.run();

            verify(scheduledHandle).cancel();
            verify(minecart, never()).setVelocity(any(Vector.class));
        }
    }

    @Test
    void tickShouldCancelTaskWhenPassengerDismounts() {
        BedrockArrivalSync sync = new BedrockArrivalSync();
        Player passenger = mock(Player.class);
        Minecart minecart = stationaryCart(passenger);
        CubexTask scheduledHandle = mock(CubexTask.class);

        try (var capture = captureTimer(minecart, scheduledHandle)) {
            sync.start(plugin, passenger, minecart);
            when(passenger.getVehicle()).thenReturn(null);
            capture.run();

            verify(scheduledHandle).cancel();
            verify(minecart, never()).setVelocity(any(Vector.class));
        }
    }

    @Test
    void tickShouldCancelTaskWhenVelocityBecomesNonZero() {
        BedrockArrivalSync sync = new BedrockArrivalSync();
        Player passenger = mock(Player.class);
        Minecart minecart = stationaryCart(passenger);
        CubexTask scheduledHandle = mock(CubexTask.class);

        try (var capture = captureTimer(minecart, scheduledHandle)) {
            sync.start(plugin, passenger, minecart);
            when(minecart.getVelocity()).thenReturn(new Vector(0.4, 0, 0));
            capture.run();

            verify(scheduledHandle).cancel();
            verify(minecart, never()).setVelocity(any(Vector.class));
        }
    }

    @Test
    void startShouldCancelExistingTaskForSameCart() {
        BedrockArrivalSync sync = new BedrockArrivalSync();
        Player passenger = mock(Player.class);
        Minecart minecart = stationaryCart(passenger);
        CubexTask firstHandle = mock(CubexTask.class);
        CubexTask secondHandle = mock(CubexTask.class);
        when(nativeScheduler.runAtEntityTimer(eq(minecart), any(Runnable.class), anyLong(), anyLong()))
                .thenReturn(firstHandle, secondHandle);

        sync.start(plugin, passenger, minecart);
        sync.start(plugin, passenger, minecart);

        verify(firstHandle, times(1)).cancel();
        verify(secondHandle, never()).cancel();
    }

    @Test
    void stopShouldBeSafeWithoutActiveTask() {
        BedrockArrivalSync sync = new BedrockArrivalSync();
        Minecart minecart = mock(Minecart.class);
        when(minecart.getUniqueId()).thenReturn(UUID.randomUUID());

        sync.stop(minecart);

        verify(nativeScheduler, never()).runAtEntityTimer(any(), any(Runnable.class), anyLong(), anyLong());
    }

    private Minecart stationaryCart(Player passenger) {
        Minecart minecart = mock(Minecart.class);
        when(minecart.getUniqueId()).thenReturn(UUID.randomUUID());
        when(minecart.isDead()).thenReturn(false);
        when(minecart.isValid()).thenReturn(true);
        when(minecart.getVelocity()).thenReturn(new Vector(0, 0, 0));
        when(passenger.getVehicle()).thenReturn(minecart);
        return minecart;
    }

    private Runnable captureScheduledTick(BedrockArrivalSync sync, Player passenger, Minecart minecart) {
        AtomicReference<Runnable> captured = new AtomicReference<>();
        when(nativeScheduler.runAtEntityTimer(eq(minecart), any(Runnable.class), anyLong(), anyLong()))
                .thenAnswer(invocation -> {
                    captured.set(invocation.getArgument(1));
                    return mock(CubexTask.class);
                });
        sync.start(plugin, passenger, minecart);
        return captured.get();
    }

    private TimerCapture captureTimer(Minecart minecart, CubexTask handle) {
        AtomicReference<Runnable> captured = new AtomicReference<>();
        when(nativeScheduler.runAtEntityTimer(eq(minecart), any(Runnable.class), anyLong(), anyLong()))
                .thenAnswer(invocation -> {
                    captured.set(invocation.getArgument(1));
                    return handle;
                });
        return new TimerCapture(captured);
    }

    private static final class TimerCapture implements AutoCloseable {
        private final AtomicReference<Runnable> captured;

        private TimerCapture(AtomicReference<Runnable> captured) {
            this.captured = captured;
        }

        void run() {
            captured.get().run();
        }

        @Override
        public void close() {
            // No static mock to release; kept for symmetry with MockedStatic usage.
        }
    }
}
