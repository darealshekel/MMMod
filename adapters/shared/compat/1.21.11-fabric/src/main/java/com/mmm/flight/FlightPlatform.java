package com.mmm.flight;

import com.mmm.hud.SummaryScreen;
import com.mmm.storage.SessionData;
import com.mmm.storage.WorldSessionContext;
import com.mmm.tracker.MiningStats;
import java.util.IdentityHashMap;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.command.argument.BlockArgumentParser;

abstract class FlightPlatform implements MiningStats.SessionObserver {
    final FlightStore store = new FlightStore();
    private final IdentityHashMap<BlockState, String> palette = new IdentityHashMap<>();

    @Override public void manualSummary(SessionData session) {
        var client = MinecraftClient.getInstance();
        client.setScreen(new SummaryScreen(session,client.currentScreen,
                WorldSessionContext.getCurrentWorldName(),"Session Summary"));
    }

    private String stateName(BlockState state) {
        return state.isAir() ? null : palette.computeIfAbsent(state,
                BlockArgumentParser::stringifyBlockState);
    }

    @Override public void record(String dimension, BlockPos pos, BlockState original) {
        var world = MinecraftClient.getInstance().world;
        if (world == null || pos == null) return;
        boolean loaded = world.isChunkLoaded(pos.getX() >> 4,pos.getZ() >> 4);
        store.record(dimension,pos.getX(),pos.getY(),pos.getZ(),stateName(original), !loaded ? null : new FlightStore.Terrain() {
            private final BlockPos.Mutable cursor = new BlockPos.Mutable();
            public String state(int x, int y, int z) { return stateName(world.getBlockState(cursor.set(x,y,z))); }
            public int grass() { return BiomeColors.getGrassColor(world,pos); }
            public int foliage() { return BiomeColors.getFoliageColor(world,pos); }
            public int water() { return BiomeColors.getWaterColor(world,pos); }
        });
    }
}
