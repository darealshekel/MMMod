package com.mmm.flight;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
import java.util.OptionalDouble;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.*;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.util.Identifier;
import org.joml.*;
import static java.lang.Math.*;

final class FlightMesh implements AutoCloseable {
    private static final RenderPipeline PIPELINE = RenderPipelines.register(RenderPipeline.builder()
            .withLocation(Identifier.of("mmm", "pipeline/flight"))
            .withVertexShader("core/position_tex_color").withFragmentShader("core/position_tex_color")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withSampler("Sampler0").withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR, VertexFormat.DrawMode.QUADS).build());
    private static final Identifier MARK_SHADER = Identifier.of("mmm","core/flight_marks");
    private static final RenderPipeline MARKS = RenderPipelines.register(RenderPipeline.builder()
            .withLocation(Identifier.of("mmm","pipeline/flight_marks"))
            .withVertexShader(MARK_SHADER).withFragmentShader(MARK_SHADER)
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withSampler("Sampler0").withCull(false)
            .withVertexFormat(VertexFormats.POSITION_TEXTURE_COLOR_LIGHT, VertexFormat.DrawMode.QUADS)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST).build());

    private record Part(GpuBuffer vertices, int indices) {
        void close() { vertices.close(); }
    }
    private final ProjectionMatrix2 projection = new ProjectionMatrix2("MMM flight", 0, 1000, false);
    private final Identifier texture = Identifier.of("mmm","flight/session");
    private final MinecraftClient client = MinecraftClient.getInstance();
    private SimpleFramebuffer target;
    private final Part land, dig;
    private final float cx, cy, cz, radius;
    private final FlightLog.Region region;
    final FlightWorld world;
    private final Vector3f[] route;
    private float fitYaw=Float.NaN, fitPitch, midX, midY, spanX, spanY;

    final boolean cutaway;
    FlightMesh(FlightLog log, FlightLog.Region region, boolean requestedCutaway) {
        int minX = Integer.MAX_VALUE, minZ = minX, minY = minX;
        int maxX = Integer.MIN_VALUE, maxZ = maxX, maxY = maxX;
        for (FlightLog.Chunk c : region.chunks.values()) {
            minX = min(minX, c.x); maxX = max(maxX, c.x + 16);
            minZ = min(minZ, c.z); maxZ = max(maxZ, c.z + 16);
            for (var entry : c.sections.entrySet()) {
                var set = entry.getValue();
                minY = min(minY, entry.getKey() * 16 + (set.nextSetBit(0) >> 8));
                maxY = max(maxY, entry.getKey() * 16 + ((set.length() - 1) >> 8) + 1);
            }
        }
        cx = (maxX + minX) * .5f;
        cz = (maxZ + minZ) * .5f;
        cy = (maxY + minY) * .5f;
        radius = (float)sqrt(pow(maxX - minX, 2) + pow(maxZ - minZ, 2) + pow(maxY - minY + 10, 2)) * .5f;
        this.region = region;
        route = smoothRoute();
        world = new FlightWorld(log, region, requestedCutaway);
        cutaway = world.cutaway;
        land = build(world, false);
        try { dig = build(world, true); }
        catch (RuntimeException error) {
            if (land != null) land.close();
            throw error;
        }
    }

    private Part build(FlightWorld world, boolean highlight) {
        var format = highlight ? VertexFormats.POSITION_TEXTURE_COLOR_LIGHT : VertexFormats.POSITION_TEXTURE_COLOR;
        try (var bytes = new BufferAllocator(512*1024)) {
            var b = new BufferBuilder(bytes, VertexFormat.DrawMode.QUADS, format);
            world.render(b, highlight, cx, cy, cz);
            if (highlight) addTrail(b);
            return upload(b);
        } catch (FlightWorld.MeshLimit limit) {
            try (var bytes = new BufferAllocator(512*1024)) {
                var b = new BufferBuilder(bytes, VertexFormat.DrawMode.QUADS, format);
                world.overview(b, highlight, cx, cy, cz);
                if (highlight) addTrail(b);
                return upload(b);
            }
        }
    }

    // Depth-tested trail samples. Never join distant breaks with a line across untouched land.
    private void addTrail(BufferBuilder b) {
        if (region.steps < 2) return;
        int samples = min(region.steps,8192);
        for (int n=0; n<samples; n++) {
            int step = (int)((long)n*(region.steps-1)/(samples-1));
            long pos = region.position(step);
            float x = FlightLog.Region.x(pos)-cx+.5f;
            float y = FlightLog.Region.y(pos)-cy+.65f;
            float z = FlightLog.Region.z(pos)-cz+.5f;
            int stamp = 1+(int)(step*30000L/(region.steps-1));
            for (int i=0;i<4;i++) {
                b.vertex(x,y,z).texture(i<2 ? -1 : 1, i==1 || i==2 ? 1 : -1)
                        .color(0xffffffff).light(stamp,4<<9);
            }
        }
    }

    private static Part upload(BufferBuilder b) {
        try (var built = b.endNullable()) {
            if (built == null) return null;
            var gpu = RenderSystem.getDevice().createBuffer(() -> "MMM flight mesh", GpuBuffer.USAGE_VERTEX, built.getBuffer());
            return new Part(gpu,built.getDrawParameters().indexCount());
        }
    }

    private void draw(RenderPass pass, Part part, GpuBufferSlice transform) {
        if (part == null) return;
        pass.setUniform("DynamicTransforms",transform);
        pass.setVertexBuffer(0,part.vertices);
        pass.drawIndexed(0,0,part.indices,1);
    }

    private void resize(int width, int height) {
        if (target != null && target.textureWidth==width && target.textureHeight==height) return;
        if (target != null) releaseTarget();
        target = new SimpleFramebuffer("MMM session",width,height,true);
        client.getTextureManager().registerTexture(texture,new AbstractTexture() {
            {
                glTexture = target.getColorAttachment();
                glTextureView = target.getColorAttachmentView();
                sampler = RenderSystem.getSamplerCache().get(FilterMode.NEAREST);
            }
            @Override public void close() {} // Attachments belong to the framebuffer.
        });
    }

    // Fit the projected occupied chunks, not a sphere spanning all the empty corners.
    private void fit(float yaw,float pitch) {
        if (yaw==fitYaw && pitch==fitPitch) return;
        fitYaw=yaw;
        fitPitch=pitch;
        float co=(float)cos(yaw), si=(float)sin(yaw);
        float up=(float)cos(pitch), forward=(float)sin(pitch);
        float x0=Float.POSITIVE_INFINITY, x1=-x0, y0=x0, y1=x1;
        float halfWidth=8*(abs(co)+abs(si));
        for (var chunk : region.chunks.values()) {
            float x=chunk.x+8-cx, z=chunk.z+8-cz;
            float px=co*x+si*z, py=forward*(si*x-co*z);
            x0=min(x0,px-halfWidth);
            x1=max(x1,px+halfWidth);
            float bottom=chunk.terrain.isEmpty() ? -6 : chunk.terrain.firstKey()-cy;
            float top=chunk.terrain.isEmpty() ? 6 : chunk.terrain.lastKey()+1-cy;
            if (cutaway) top-=12;
            y0=min(y0,py+up*bottom-halfWidth*forward);
            y1=max(y1,py+up*max(top,bottom+1)+halfWidth*forward);
        }
        midX=(x0+x1)/2;
        midY=(y0+y1)/2;
        spanX=x1-x0;
        spanY=y1-y0;
    }

    // Average consecutive groups before following fast digs. Following individual
    // positions would send the camera across the entire pit several times per second.
    private Vector3f[] smoothRoute() {
        if (region.steps < 5000) return null;
        int size = 1024;
        Vector3f[] bins = new Vector3f[size];
        for (int i=0;i<size;i++) {
            int from = (int)((long)i*region.steps/size);
            int to = (int)((long)(i+1)*region.steps/size);
            var mean = new Vector3f();
            for (int j=from;j<to;j++) {
                long p=region.position(j);
                mean.add(FlightLog.Region.x(p)-cx,FlightLog.Region.y(p)-cy,FlightLog.Region.z(p)-cz);
            }
            bins[i]=mean.div(to-from).add(.5f,.5f,.5f);
        }
        var result = new Vector3f[size];
        for (int i=0;i<size;i++) {
            Vector3f point = new Vector3f();
            float sum = 0;
            for (int j=max(0,i-24);j<=min(size-1,i+24);j++) {
                float weight = 25-abs(j-i);
                point.fma(weight,bins[j]);
                sum+=weight;
            }
            result[i]=point.div(sum);
        }
        return result;
    }

    private Vector3f follow(float progress) {
        if (route!=null) {
            float head=progress*(route.length-1);
            int i=min((int)head,route.length-2);
            return new Vector3f(route[i]).lerp(route[i+1],head-i);
        }
        Vector3f focus=new Vector3f();
        if (region.steps==0) return focus.set(region.lastX-cx+.5f,region.lastY-cy+.5f,region.lastZ-cz+.5f);
        float head=progress*(region.steps-1);
        int window=clamp(region.steps/45,2,48);
        float weight=0;
        for (int i=-window;i<=window;i++) {
            float index=clamp(head+i,0,region.steps-1f);
            int lo=(int)index;
            long a=region.position(lo),b=region.position(min(lo+1,region.steps-1));
            float f=index-lo, k=window+1-abs(i);
            focus.add(k*((1-f)*(FlightLog.Region.x(a)-cx)+f*(FlightLog.Region.x(b)-cx)),
                      k*((1-f)*(FlightLog.Region.y(a)-cy)+f*(FlightLog.Region.y(b)-cy)),
                      k*((1-f)*(FlightLog.Region.z(a)-cz)+f*(FlightLog.Region.z(b)-cz)));
            weight+=k;
        }
        return focus.div(weight).add(.5f,.5f,.5f);
    }

    void render(DrawContext ctx,int w,int viewport,int h,FlightTimeline.Frame frame,float yaw,float pitch,float zoom) {
        float t=frame.pull(), elapsed=frame.elapsed(), duration=frame.duration();
        int width = client.getWindow().getScaledWidth();
        int scaleFactor = client.getWindow().getScaleFactor();
        resize(width*scaleFactor,h*scaleFactor);
        fit(yaw,.87f+pitch);
        // The stats panel can slide in without changing the size of a block.
        float scale = min((viewport-24f)/spanX, (h-99f)/spanY);
        float progress = frame.progress();
        float launch = max(0,1-max(elapsed,0)/1.15f);
        launch = launch*launch*(3-2*launch);
        float density = clamp((region.steps-1600)/50000f,0,1);
        float framing = (1+(.48f-.22f*density)*frame.dive())/((1+1.35f*launch)*(1+3.4f*density));
        float close = max(scale, min(viewport/28f, h/22f)*framing);
        float flightScale = zoom*scale*(float)pow(close/scale,1-t);
        float center=t*scale*zoom/flightScale;
        var focus = new Vector3f();
        float heading = 0;
        if (t<1) {
            focus = follow(progress).mul(1-center);
            // Anticipate corners without whipping around 180 degrees when a row reverses.
            var tangent = follow(min(1,progress+.09f)).sub(follow(max(0,progress-.09f)));
            heading = (.78f*tangent.x+.69f*tangent.z)/(12+tangent.length())*(1-density);
        }
        float depth = min(105f / radius, flightScale);
        Matrix4f camera = new Matrix4f()
                .translate(w*.5f-midX*t*scale*zoom, h*.5f+(midY*scale*zoom-10)*t, -500)
                .scale(flightScale, -flightScale, depth)
                .rotateX(.87f+pitch+(1-t)*(.30f*launch-.16f-.32f*frame.dive()))
                .rotateY(yaw+(1-t)*(heading-.38f+.48f*launch))
                .translate(-focus.x,-focus.y,-focus.z);
        var uniforms = RenderSystem.getDynamicUniforms();
        var landTransform = uniforms.write(camera,new Vector4f(1f),new Vector3f(),new Matrix4f());
        // Limit the flash to a small group even at tens of thousands of breaks per second.
        float flash = clamp(10f * duration / max(1,region.steps), .002f, .052f);
        var timing = new Vector4f(elapsed,duration,flash,frame.wide() ? -1 : 1-t);
        var digTransform = uniforms.write(camera,timing,new Vector3f(density,0,0),new Matrix4f());
        var ortho = projection.set(width,h);
        var pool = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        var indices = pool.getIndexBuffer(max(6,max(land==null?0:land.indices,dig==null?0:dig.indices)));
        var atlas = client.getTextureManager().getTexture(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "MMM session",target.getColorAttachmentView(),OptionalInt.of(0),target.getDepthAttachmentView(),OptionalDouble.of(1))) {
            pass.setPipeline(PIPELINE);
            pass.setUniform("Projection",ortho);
            pass.bindTexture("Sampler0",atlas.getGlTextureView(),atlas.getSampler());
            pass.setIndexBuffer(indices,pool.getIndexType());
            draw(pass,land,landTransform);
            int reveal = round(w * scaleFactor * frame.wipe());
            if (dig != null && reveal > 0 && (elapsed < 0 || (region.steps > 0 && elapsed < duration + .85f))) {
                if (frame.wipe()<1) pass.enableScissor(0,0,reveal,h*scaleFactor);
                pass.setPipeline(MARKS);
                pass.setUniform("Projection",ortho);
                draw(pass,dig,digTransform);
                if (frame.wipe()<1) pass.disableScissor();
            }
        }
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED,texture,0,0,0,0,width,h,width,h);
    }

    private void releaseTarget() {
        client.getTextureManager().destroyTexture(texture);
        target.delete();
        target = null;
    }

    @Override public void close() {
        if (target!=null) releaseTarget();
        projection.close();
        if (land!=null) land.close();
        if (dig!=null) dig.close();
    }
}
