package com.mmm.flight;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;

/** A detached view of client chunk slices, meshed using Minecraft's real baked models and atlas. */
final class FlightWorld implements BlockRenderView {
    private static final BlockState AIR = Blocks.AIR.getDefaultState();
    private final FlightLog.Region region;
    private final BlockState[] palette;
    private final Map<FlightLog.Chunk, int[]> ceilings = new HashMap<>();
    private boolean mined;
    private LongOpenHashSet excavated;
    final boolean cutaway;

    FlightWorld(FlightLog log, FlightLog.Region region, boolean cutaway) {
        this.region = region;
        palette = new BlockState[log.palette.size()+1];
        palette[0] = AIR;
        for (int i=1; i<palette.length; i++) {
            try {
                palette[i] = BlockArgumentParser.block(Registries.BLOCK,
                        log.palette.get(i-1), false).blockState();
            } catch (CommandSyntaxException missingMod) { palette[i] = AIR; }
        }
        this.cutaway = cutaway;
        if (!cutaway) return;
        for (var c : region.chunks.values()) {
            int[] tops = new int[256];
            java.util.Arrays.fill(tops,Integer.MIN_VALUE);
            for (var section : c.sections.entrySet()) {
                var bits = section.getValue();
                for (int n=bits.nextSetBit(0);n>=0;n=bits.nextSetBit(n+1))
                    tops[n&255] = Math.max(tops[n&255],section.getKey()*16+(n>>8));
            }
            // Extend the typical dig height across the unmined rim, so a single
            // high break does not leave a wall around an otherwise exposed pit.
            int[] sorted = tops.clone();
            java.util.Arrays.sort(sorted);
            int first = 0;
            while (first < 255 && sorted[first]==Integer.MIN_VALUE) first++;
            int rim = sorted[(first+255)/2];
            ceilings.put(c,tops);
            for (int i=0;i<256;i++) {
                if (tops[i]==Integer.MIN_VALUE) tops[i] = rim;
            }
        }
    }

    SoundEvent breakSound(int step) {
        long pos = region.position(step);
        int x = FlightLog.Region.x(pos), z = FlightLog.Region.z(pos);
        var chunk = region.chunks.get(FlightLog.key(x,z));
        if (chunk == null) return null;
        short[] row = chunk.terrain.get(FlightLog.Region.y(pos));
        if (row == null) return null;
        BlockState state = palette[row[(x&15)+(z&15)*16]];
        return state.isAir() ? null : state.getSoundGroup().getBreakSound();
    }

    @Override public BlockState getBlockState(BlockPos pos) {
        int x=pos.getX(), y=pos.getY(), z=pos.getZ();
        var c = region.chunks.get(FlightLog.key(x,z));
        if (c == null || (cutaway && y > ceilings.get(c)[(x&15)+(z&15)*16])) return AIR;
        short[] row = c.terrain.get(y);
        if (row == null) return AIR;
        if (excavated != null) {
            if (excavated.contains(pos.asLong())) return AIR;
        } else if (mined != region.contains(x,y,z)) return AIR;
        return palette[row[(x & 15) + (z & 15)*16]];
    }

    @Override public int getColor(BlockPos pos, ColorResolver resolver) {
        var c = region.chunks.get(FlightLog.key(pos.getX(),pos.getZ()));
        if (c == null) return 0xffffff;
        return resolver == BiomeColors.WATER_COLOR ? c.water :
                resolver == BiomeColors.FOLIAGE_COLOR ? c.foliage : c.grass;
    }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Override public int getHeight() { return 4096; }
    @Override public int getBottomY() { return -2048; }
    @Override public LightingProvider getLightingProvider() { return null; }
    @Override public int getLightLevel(LightType type, BlockPos pos) { return 15; }
    @Override public int getBaseLightLevel(BlockPos pos, int darkness) { return 15-darkness; }
    @Override public float getBrightness(Direction face, boolean shade) {
        if (!shade) return 1;
        return switch (face) {
            case UP -> 1f;
            case DOWN -> .42f;
            case NORTH, SOUTH -> .83f;
            default -> .66f;
        };
    }

    void render(VertexConsumer output, boolean highlight, float cx, float cy, float cz) {
        mined = highlight;
        var renderer = MinecraftClient.getInstance().getBlockRenderManager();
        var matrices = new MatrixStack();
        var random = Random.create(0);
        var vertices = new Vertices(output, highlight);
        var pos = new BlockPos.Mutable();
        if (highlight && region.steps > 0) {
            // Bake each block against the neighbours still present just before it breaks.
            // This includes newly exposed faces but never redraws a buried interior wall.
            excavated = new LongOpenHashSet(Math.min(region.count, 200_000));
            int stride = Math.ceilDiv(region.steps, 480);
            try {
                for (int i=0; i<region.steps; i++) {
                    if (vertices.count > 3_000_000) throw new MeshLimit();
                    long packed = region.position(i);
                    pos.set(FlightLog.Region.x(packed),FlightLog.Region.y(packed),FlightLog.Region.z(packed));
                    BlockState state = getBlockState(pos);
                    if (state.isAir()) continue;
                    vertices.stamp = stamp(i);
                    vertices.mark(pos,cx,cy,cz);
                    matrices.push();
                    matrices.translate(pos.getX()-cx,pos.getY()-cy,pos.getZ()-cz);
                    random.setSeed(state.getRenderingSeed(pos));
                    var parts = renderer.getModel(state).getParts(random);
                    renderer.renderBlock(state,pos,this,matrices,vertices,true,parts);
                    // Sample debris only, never the break sequence. Reuse the exact model and tint.
                    if (i % stride == 0 || i == region.steps-1) {
                        for (int chip=1; chip<=3; chip++) {
                            vertices.piece = chip;
                            renderer.renderBlock(state,pos,this,matrices,vertices,false,parts);
                        }
                        vertices.piece = 0;
                    }
                    matrices.pop();
                    excavated.add(pos.asLong());
                }
            } finally {
                excavated = null;
            }
            return;
        }
        var adjacent = new BlockPos.Mutable();
        Direction[] directions = Direction.values();
        for (var c : region.chunks.values()) {
            int[] ceiling = !highlight ? ceilings.get(c) : null;
            for (var layer : c.terrain.entrySet()) {
                int y = layer.getKey();
                short[] row = layer.getValue();
                for (int i=0; i<256; i++) {
                    if (vertices.count > 3_000_000) throw new MeshLimit();
                    if (row[i] == 0 || (ceiling!=null && y>ceiling[i])) continue;
                    int x=c.x+(i&15), z=c.z+(i>>4);
                    if (region.contains(x,y,z) != mined) continue;
                    BlockState state = palette[row[i]];
                    if (state.isAir()) continue;
                    pos.set(x,y,z);
                    if (highlight) vertices.mark(pos,cx,cy,cz);
                    if (state.isOpaque()) {
                        boolean exposed = false;
                        for (Direction side : directions) {
                            if (!getBlockState(adjacent.set(pos).move(side)).isOpaque()) {
                                exposed = true;
                                break;
                            }
                        }
                        if (!exposed) continue;
                    }
                    matrices.push();
                    matrices.translate(x-cx,y-cy,z-cz);
                    vertices.offset(0,0,0);
                    random.setSeed(state.getRenderingSeed(pos));
                    renderer.renderBlock(state, pos, this, matrices, vertices, true, renderer.getModel(state).getParts(random));
                    matrices.pop();
                    if (!state.getFluidState().isEmpty()) {
                        vertices.offset(c.x-cx, (y & ~15)-cy, c.z-cz);
                        renderer.renderFluid(pos, this, vertices, state, state.getFluidState());
                    }
                }
            }
        }
    }

    static final class MeshLimit extends RuntimeException {}

    private int stamp(int i) {
        return 1 + (int)(i * 30000L / Math.max(1,region.steps-1));
    }

    // For exceptionally large digs, retain one real surface model per distant map cell.
    // All positions remain in the log, even when several fit into a single screen pixel.
    void overview(VertexConsumer output, boolean highlight, float cx, float cy, float cz) {
        mined = highlight;
        var renderer = MinecraftClient.getInstance().getBlockRenderManager();
        var matrices = new MatrixStack();
        var random = Random.create(0);
        var vertices = new Vertices(output, highlight);
        int step = 1;
        while (step < 16 && region.chunks.size() * 256 / (step*step) > 64000) step *= 2;
        // Keep the first arrival in each map cell even when collapsing a huge dig.
        Map<FlightLog.Chunk,short[]> arrivals = new java.util.IdentityHashMap<>();
        if (highlight && region.steps > 0) {
            for (int i=0; i<region.steps; i++) {
                long packed = region.position(i);
                int x = FlightLog.Region.x(packed), z = FlightLog.Region.z(packed);
                var chunk = region.chunks.get(FlightLog.key(x,z));
                var times = arrivals.computeIfAbsent(chunk,k -> new short[256]);
                int cell = (x&15)/step*step + (z&15)/step*step*16;
                if (times[cell]==0) times[cell]=(short)stamp(i);
            }
        }
        for (var c : region.chunks.values()) {
            int[] heights = new int[256];
            java.util.Arrays.fill(heights, Integer.MIN_VALUE);
            BlockPos[] tops = new BlockPos[256];
            for (var layer : c.terrain.entrySet()) {
                int y = layer.getKey();
                for (int i=0; i<256; i++) {
                    if (layer.getValue()[i] == 0 || (!highlight && cutaway && y>ceilings.get(c)[i])) continue;
                    int x = i&15, z = i>>4, cell = (x/step)*step + (z/step)*step*16;
                    if (heights[cell] >= y || region.contains(c.x+x,y,c.z+z) != highlight) continue;
                    tops[cell] = new BlockPos(c.x+x, y, c.z+z);
                    heights[cell] = y;
                }
            }
            for (int i=0; i<256; i++) {
                var pos = tops[i];
                if (pos == null) continue;
                if (arrivals.containsKey(c)) vertices.stamp = arrivals.get(c)[i];
                matrices.push();
                if (highlight) {
                    vertices.mark(pos,cx,cy,cz);
                    // A sampled mark still belongs to exactly one recorded position.
                    matrices.translate(pos.getX()-cx,pos.getY()-cy,pos.getZ()-cz);
                } else {
                    matrices.translate(c.x+(i&15)-cx, heights[i]-cy+1-step, c.z+(i>>4)-cz);
                    matrices.scale(step,step,step);
                }
                var state = getBlockState(pos);
                random.setSeed(state.getRenderingSeed(pos));
                renderer.renderBlock(state,pos,this,matrices,vertices,false,renderer.getModel(state).getParts(random));
                matrices.pop();
            }
        }
    }

    // UV2 carries the break time, 3 bits per local coordinate and a debris index.
    private static final class Vertices implements VertexConsumer {
        final VertexConsumer target;
        final boolean highlight;
        int count, stamp, piece;
        final org.joml.Vector3f origin = new org.joml.Vector3f();
        void mark(BlockPos pos,float cx,float cy,float cz) {
            origin.set(pos.getX()-cx,pos.getY()-cy,pos.getZ()-cz);
        }
        float x, y, z;
        Vertices(VertexConsumer target, boolean highlight) { this.target=target; this.highlight=highlight; }
        void offset(float x, float y, float z) { this.x=x; this.y=y; this.z=z; }
        public VertexConsumer vertex(float a, float b, float c) {
            count++;
            target.vertex(a+x,b+y,c+z);
            if (highlight) {
                int local = fraction(a-origin.x) | (fraction(b-origin.y)<<3) | (fraction(c-origin.z)<<6);
                target.light(stamp,local | (piece << 9));
            }
            return this;
        }
        private static int fraction(float t) { return Math.clamp(Math.round(t*7),0,7); }
        public VertexConsumer color(int r, int g, int b, int a) {
            target.color(r,g,b,a);
            return this;
        }
        public VertexConsumer color(int c) { return color(c>>16&255,c>>8&255,c&255,c>>>24); }
        public VertexConsumer lineWidth(float width) { return this; }
        public VertexConsumer texture(float u, float v) { target.texture(u,v); return this; }
        public VertexConsumer light(int u, int v) { return this; }
        public VertexConsumer overlay(int u, int v) { return this; }
        public VertexConsumer normal(float x, float y, float z) { return this; }
    }
}
