package com.mmm.flight;

import com.mmm.storage.SessionData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.util.math.BlockPos;

/** Synthetic open pit, sampled underground in the test world. Never updates live mining data. */
public final class FlightStress {
    public static void generate(MinecraftClient client, Path folder) throws Exception {
        var world = client.world;
        var pos = new BlockPos.Mutable();
        var log = new FlightLog();
        var session = new SessionData(System.currentTimeMillis()-14400000L);
        session.endTimeMs = session.startTimeMs + 14400000L;
        session.wallDurationMs = 14400000L;
        int x0 = (client.player.getBlockX() & ~15)-96;
        int z0 = (client.player.getBlockZ() & ~15)-96;
        int sampled = 0;
        for (int layer=0;layer<5;layer++) {
            int y = 28-layer;
            for (int row=0;row<200;row++) {
                int z = z0 + ((layer&1)==0 ? row : 199-row);
                for (int col=0;col<200;col++) {
                    int x = x0 + ((row&1)==0 ? col : 199-col);
                    var chunk = log.add("minecraft:overworld",x,y,z);
                    if (chunk.terrain.isEmpty()) {
                        boolean loaded = world.isChunkLoaded(chunk.x>>4,chunk.z>>4);
                        for (int level=19;level<=28;level++) {
                            short[] ids = log.layer(chunk,level);
                            for (int i=0;i<256;i++) {
                                pos.set(chunk.x+(i&15),level,chunk.z+(i>>4));
                                var state = loaded ? world.getBlockState(pos) : Blocks.STONE.getDefaultState();
                                if (!state.isOpaque() || !state.getFluidState().isEmpty())
                                    state = Blocks.STONE.getDefaultState();
                                else if (loaded) sampled++;
                                ids[i] = log.paletteIndex(BlockArgumentParser.stringifyBlockState(state));
                            }
                        }
                    }
                    short id = chunk.terrain.get(y)[(x&15)+(z&15)*16];
                    String key = log.palette.get(id-1).split("\\[",2)[0];
                    session.blockBreakdown.merge(key,1L,Long::sum);
                    session.totalBlocks++;
                }
            }
        }
        var region = log.regions.get("minecraft:overworld");
        if (region.count!=200000 || region.steps!=200000 || log.partial()) throw new AssertionError("Incomplete test pit");
        Files.createDirectories(folder);
        log.save(folder.resolve("latest-short.flight"),session.startTimeMs);
        Files.write(folder.resolve("latest-short.txt"),List.of("200K test pit (simulated)",session.serialise()));
        Files.writeString(folder.resolve("fixture.txt"),"Sampled solid cells: "+sampled+" / "+log.chunkCount()*2560+
                "; remaining cells filled with stone. "+session.blockBreakdown);
    }
}
