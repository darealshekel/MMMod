package com.mmm.flight;

import com.mmm.hud.SummaryScreen;
import com.mmm.storage.SessionData;
import com.mmm.storage.WorldSessionContext;
import com.mmm.tracker.MiningStats;
import com.mmm.ui.BoardPlatform;
import java.util.IdentityHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import com.mmm.util.BlockBreakdownCatalog;

abstract class FlightPlatform implements MiningStats.SessionObserver {
    final FlightStore store = new FlightStore();
    private final IdentityHashMap<BlockState, String> palette = new IdentityHashMap<>();

    @Override public void manualSummary(SessionData session) {
        BoardPlatform.open(new SummaryScreen(session,BoardPlatform.currentScreen(),
                WorldSessionContext.getCurrentWorldName(),"Session Summary"));
    }

    private String stateName(BlockState state) {
        return state.isAir() ? null : palette.computeIfAbsent(state,
                s -> BlockBreakdownCatalog.blockId(s.getBlock()));
    }

    @Override public void record(String dimension, BlockPos pos, BlockState original) {
        var world = Minecraft.getInstance().level;
        if (world == null || pos == null) return;
        boolean loaded = world.hasChunkAt(pos);
        store.record(dimension,pos.getX(),pos.getY(),pos.getZ(),stateName(original), !loaded ? null : new FlightStore.Terrain() {
            private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            public String state(int x, int y, int z) { return stateName(world.getBlockState(cursor.set(x,y,z))); }
        });
    }
}
