package com.mmm.smoke.mixin;

import com.mmm.flight.SessionFlight;
import com.mmm.smoke.FlightSmoke;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = SessionFlight.class, remap = false)
abstract class FlightClockMixin {
    // Advance replay time only after a completed render, independent of GPU readback time.
    @Redirect(method = {"render", "seconds"}, at = @At(value = "INVOKE", target = "Ljava/lang/System;nanoTime()J"))
    private long frameTime() {
        return FlightSmoke.replayTime();
    }
}
