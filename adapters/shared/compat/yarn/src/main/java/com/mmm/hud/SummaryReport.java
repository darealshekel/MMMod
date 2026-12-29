package com.mmm.hud;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.mmm.flight.FlightRecorder;
import com.mmm.storage.SessionData;
import com.mmm.storage.WorldSessionContext;
import com.mmm.tracker.MiningStats;
import com.mmm.ui.MmmUi;
import com.mmm.util.UiFormat;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.MathHelper;

abstract class SummaryReport extends SessionScreen
{
    private static final int GOLD = 0xffffb54d, WHITE = 0xfffaf7f4, MUTED = 0xffb4aebc;
    private static final int RED = 0xffff5048, TRACK = 0xff302930;
    private static final int LIST = TOP + 49, ROW = 34;
    private final ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
    private final ItemStack clock = new ItemStack(Items.CLOCK);
    private int margin, split, leftWidth, rightX, rightWidth, graphHeight;
    private int leftScroll, rightScroll, maxLeft, maxRight;
    private boolean dragging, dragRight;
    private String hover;

    private static final Map<String, String> NAME_CACHE = new LinkedHashMap<>();
    private static final Map<String, ItemStack> ICON_CACHE = new LinkedHashMap<>();
    private final SessionData session;
    private final Screen parent;
    private final String worldName;
    private final String heading;
    private final List<BlockBreakdownEntry> allEntries = new ArrayList<>();
    private final List<BlockBreakdownEntry> filteredEntries = new ArrayList<>();

    private TextFieldWidget searchField;
    private final SessionActivity activity = new SessionActivity();
    private boolean clipboardMessageVisible;
    private long openedAtMs;
    private FlightView flight;
    private boolean details;

    record ActivityRow(String name, long millis, int color) {}
    private int headingWidth;

    SummaryReport(SessionData session, Screen parent, String worldName, String heading, boolean details)
    {
        super(SummaryScreen.literal(heading));
        this.details = details;
        this.session = session;
        this.parent = parent;
        this.worldName = worldName;
        this.heading = heading;
    }

    @Override
    protected void init()
    {
        this.clearChildren();
        setFocused(null);
        dragging = false;
        this.clipboardMessageVisible = false;
        this.openedAtMs = System.currentTimeMillis();
        ensureCursorVisible();
        if (!details)
        {
            if (flight == null)
            {
                var recording = FlightRecorder.preview(session);
                buildBreakdownEntries();
                var top = allEntries.isEmpty() ? null : allEntries.get(0);
                boolean known = top != null && top.count() > 0 && session.totalBlocks > 0;
                flight = new FlightView(this, recording, session, worldName,
                        known ? top.icon() : ItemStack.EMPTY,
                        known ? top.name() : "Not recorded",
                        known ? top.share(session.totalBlocks) : "");
            }
            for (ButtonWidget button : flight.buttons(width, height, () -> {
                flight.finish();
                flight.close();
                details = true;
                init();
            }, this::close)) addDrawableChild(button);
            return;
        }
        buildBreakdownEntries();

        margin = MathHelper.clamp(width/32, 10, 28);
        split = width - MathHelper.clamp(width * 37 / 100, 140, 330);
        leftWidth = split - 2*margin;
        rightX = split + margin;
        rightWidth = width - rightX - margin;
        graphHeight = MathHelper.clamp(height/5, 42, 106);
        String query = searchField == null ? "" : searchField.getText();
        searchField = new TextFieldWidget(textRenderer, rightX + 6, TOP + 25, rightWidth - 12, 13, SummaryScreen.literal("Search blocks"));
        searchField.setMaxLength(64);
        searchField.setDrawsBackground(false);
        searchField.setEditableColor(WHITE);
        searchField.setText(query);
        searchField.setChangedListener(value -> refreshFilteredEntries());
        addDrawableChild(searchField);
        activity.load(session, client);
        boolean canReplay = FlightRecorder.available(session);
        int actionsRight = addReportBack(width - margin);
        headingWidth = actionsRight - margin - (canReplay ? 150 : 101);
        if (canReplay) {
            action("Replay", actionsRight - 144, () -> {
                if (flight == null) {
                    client.setScreen(new SummaryScreen(session, this, worldName, heading));
                } else {
                    flight.replay();
                    details = false;
                    init();
                }
            });
        }
        action("Share", actionsRight - 95, () ->
                client.setScreen(com.mmm.ui.ProgressShareScreen.session(this, session, worldName)));
        action("Copy", actionsRight - 46, () -> {
            client.keyboard.setClipboard(buildShareText());
            clipboardMessageVisible = true;
        });
        refreshFilteredEntries();
    }

    private void action(String name, int x, Runnable press) {
        addDrawableChild(SummaryScreen.button(name, x, TOP - 35, 46, 18, press));
    }

    @Override void renderReport(int mx, int my, float delta) {
        var c = context;
        ensureCursorVisible();
        if (!details) {
            flight.render(width, height);
            widgets(mx, my, delta);
            return;
        }
        hover = null;
        float t = MathHelper.clamp((System.currentTimeMillis()-openedAtMs)/510f,0,1);
        float progress = 1 - (1-t)*(1-t)*(1-t);
        reportHeader(margin, split, headingWidth);
        fit(clipboardMessageVisible ? "Copied to clipboard" : worldName,margin,TOP - 21,
                headingWidth,clipboardMessageVisible ? GOLD : MUTED);
        c.enableScissor(0,TOP-3,split,height);
        drawReport(mx, my, progress);
        c.disableScissor();
        drawBlocks(mx, my, progress);
        scrollbar(false);
        scrollbar(true);
        widgets(mx,my,delta);
        if (searchField.getText().isEmpty() && !searchField.isFocused())
            fit("Search blocks...", rightX+6,TOP+25,rightWidth-12,MUTED);
        if (hover != null) c.drawOrderedTooltip(textRenderer,
                textRenderer.wrapLines(SummaryScreen.literal(hover), Math.min(width-30,215)),mx,my);
    }

    private void drawReport(int mx, int my, float progress) {
        var c = context;
        boolean narrow = leftWidth < 264;
        int gap = 6;
        int hero = leftWidth / 2;
        int statsHeight = narrow ? 66 : 34;
        int chart = TOP + 55 + statsHeight;
        int goal = chart + graphHeight + 38;
        boolean showGoal = FlightRecorder.current(session);
        int activityY = goal + (showGoal ? 47 : 0);
        var activities = activity.rows;
        boolean tracked = activities.length > 0;
        maxLeft = Math.max(0,activityY+30+(tracked ? activities.length*18 : 16) + 14-height);
        leftScroll = Math.min(leftScroll,maxLeft);
        int y = TOP-leftScroll + (int)((1-progress)*6);
        int second = margin+hero;
        int icon = leftWidth >= 207 ? 20 : 0;
        if (icon > 0) {
            c.drawItem(pickaxe,margin,y);
            c.drawItem(clock,second,y);
        }
        fit("Blocks mined",margin+icon,y+4,hero-icon-2,MUTED);
        fit("Blocks / hour",second+icon,y+4,hero-icon,MUTED);
        big(number(session.totalBlocks),margin,y+20,hero-gap,2.5f,GOLD);
        big(number(session.getAverageBlocksPerHour()),second,y+20,leftWidth-hero-gap,2.5f,WHITE);
        int columns = narrow ? 2 : 4;
        int cell = leftWidth/columns;
        String[] labels = {"Session IGT","Elapsed","Best hour","Best streak"};
        String[] values = {formatClock(session.getActiveDurationMs()),formatClock(session.getWallDurationMs()),
                number(session.getBestHourBlocks()),formatClock(session.bestStreakSeconds*1000)};
        for (int i=0;i<4;i++) {
            int x = margin + cell*(i%columns);
            int line = y+49+32*(i/columns);
            fit(labels[i],x,line,cell-2,MUTED);
            big(values[i],x,line+12,cell-3,cell>=90 ? 1.2f : 1f,WHITE);
        }
        drawPace(chart-leftScroll,progress,mx,my);
        if (showGoal) drawGoal(goal-leftScroll,progress);
        int top = activityY-leftScroll;
        text("Time breakdown",margin,top,WHITE);
        long duration = session.getActiveDurationMs();
        if (!tracked) {
            fit(activity.status,margin,top+16,leftWidth,MUTED);
            return;
        }
        right(formatClock(duration),margin+leftWidth,top,WHITE);
        int cursor = margin;
        for (int i=0; i<activities.length; i++) {
            var a = activities[i];
            long amount = a.millis();
            double fraction = Math.min(1,amount/(double)Math.max(1,duration));
            int color = a.color();
            int next = Math.min(margin+leftWidth,cursor+(int)Math.round(leftWidth*fraction));
            c.fill(cursor,top+15,next,top+20,color);
            cursor = next;
            int row = top+30+i*18;
            c.fill(margin,row+1,margin+5,row+6,color);
            String name = a.name();
            String share = String.format(Locale.US,"%.1f%%",100*fraction);
            String value = narrow ? share : formatClock(amount)+"   "+share;
            fit(name,margin+11,row,leftWidth-textRenderer.getWidth(value)-16,amount>0?WHITE:MUTED);
            right(value,margin+leftWidth,row,amount>0?WHITE:MUTED);
            if (mx>=margin && mx<split && my>=TOP && my>=row-4 && my<row+13)
                hover = name+"  "+formatClock(amount)+"\n"+NOTES[i];
        }
    }

    private void drawGoal(int y,float progress) {
        var c = context;
        var goal = MiningStats.getDailyGoalProgress();
        text("Today's goal",margin,y,WHITE);
        if (!goal.enabled()) { right("Off",margin+leftWidth,y,MUTED); return; }
        right(UiFormat.formatGoalPercent(goal),margin+leftWidth,y,GOLD);
        double fraction = Math.min(1,goal.current()/(double)Math.max(1,goal.target()));
        c.fill(margin,y+14,margin+leftWidth,y+18,TRACK);
        c.fill(margin,y+14,margin+(int)Math.round(leftWidth*fraction*progress),y+18,GOLD);
        String total = UiFormat.formatProgress(goal.current(),goal.target());
        String eta = "ETA: "+MiningStats.getEstimatedTimeToDailyGoal();
        fit(total,margin,y+24,leftWidth,MUTED);
        if (textRenderer.getWidth(eta+total)+12<leftWidth) right(eta,margin+leftWidth,y+24,MUTED);
    }

    private void drawPace(int y,float phase,int mx,int my) {
        var c = context;
        text("Mining pace",margin,y,WHITE);
        int count = session.miningRateBuckets.size();
        if (count==0) { fit("No pace data recorded",margin,y+20,leftWidth,MUTED); return; }
        int x = margin+2, w = leftWidth-5, base = y+15+graphHeight;
        int peak = session.getPeakBlocksPerHour();
        boolean focus = mx>=x && mx<=x+w && my>=Math.max(TOP,y+14) && my<=base;
        int cursor = MathHelper.clamp(mx-x,0,w);
        for (int row=1;row<=3;row++) {
            int py = base - (row-1)*graphHeight/2;
            c.fill(x,py,x+w,py+1,0x19efcbd1);
        }
        int previous = -1;
        for (int i=0;i<=Math.round(phase*w);i++) {
            float offset = i*(count-1f)/w;
            int low = (int)offset;
            float f = offset-low;
            float rate = MathHelper.lerp(f*f*(3-2*f),rate(low),rate(Math.min(low+1,count-1)));
            int py = base - Math.round(graphHeight * Math.min(1,rate/Math.max(1,peak)));
            gradient(x+i,py,x+i+1,base+1,0x91e00000,0x09e00000);
            if (previous<0) previous=py;
            c.fill(x+i,Math.min(previous,py)-1,x+i+1,Math.max(previous,py)+1,RED);
            previous=py;
        }
        String label = "Peak "+UiFormat.formatCompact(peak)+"/h";
        if (focus) {
            c.fill(mx,y+14,mx+1,base+1,0x88ffffff);
            int bucket = Math.round(cursor*(count-1f)/w);
            label = formatGraphTimeLabel(bucket*60L)+"  "+number(rate(bucket))+"/h";
        } else {
            int end = x+Math.round(phase*w);
            c.fill(end-2,previous-2,end+2,previous+2,GOLD);
        }
        big(label,margin+Math.max(68,leftWidth-textRenderer.getWidth(label)),y,leftWidth-68,1f,focus?GOLD:MUTED);
        text("0s",margin,base+7,MUTED);
        right(formatGraphTimeLabel(session.getActiveDurationMs()/1000),margin+leftWidth,base+7,MUTED);
    }

    private int rate(int i) {
        return (int)session.getBucketBlocksPerHour(session.miningRateBuckets.get(i));
    }

    private void drawBlocks(int mx,int my,float progress) {
        var c = context;
        text("Block types",rightX,TOP,WHITE);
        right(number(filteredEntries.size()),width-margin,TOP,GOLD);
        reportField(rightX, TOP + 19, rightWidth, searchField.isFocused());
        c.enableScissor(split,LIST,width,height);
        if (filteredEntries.isEmpty()) fit(allEntries.isEmpty() ? "No blocks recorded" : "No matching blocks",rightX,LIST+4,rightWidth,MUTED);
        for (int i=rightScroll/ROW;i<filteredEntries.size();i++) {
            int y = LIST+i*ROW-rightScroll;
            if (y>=height) break;
            var entry = filteredEntries.get(i);
            double share = entry.count()/(double)Math.max(1,session.totalBlocks);
            String percent = entry.share(session.totalBlocks);
            int x = rightX+25;
            boolean over = mx>=split && my>=Math.max(y,LIST) && my<y+ROW;
            if (over) {
                c.fill(rightX-4,y-2,width-margin+4,y+ROW-2,0xff241d23);
                hover = entry.name()+"   "+number(entry.count())+" ("+percent+")";
            }
            c.drawItem(entry.icon(),rightX,y+4);
            fit(entry.name(),x,y+1,rightWidth-25,WHITE);
            String value = number(entry.count());
            fit(value,x,y+13,rightWidth-25,i==0 ? GOLD : WHITE);
            if (textRenderer.getWidth(value+percent)+32<rightWidth)
                right(percent,width-margin,y+13,MUTED);
            c.fill(x,y+25,width-margin,y+27,TRACK);
            int bar = (int)Math.round((rightWidth-25)*Math.min(share,1)*progress);
            if (bar>0) c.fill(x,y+25,x+bar,y+27,i==0 ? GOLD : RED);
        }
        c.disableScissor();
    }
    private void scrollbar(boolean blocks) {
        var c = context;
        int range = blocks?maxRight:maxLeft;
        if (range<=0) return;
        int x = (blocks?width:split)-5;
        int y = blocks?LIST:TOP;
        int track = height-y-6;
        int thumb = Math.max(12,track*track/(range+track));
        int start = y + (track-thumb)*(blocks?rightScroll:leftScroll)/range;
        c.fill(x,start,x+2,start+thumb,0xff69535a);
    }

    private void scrollTo(double my) {
        int start = dragRight?LIST:TOP;
        int range = dragRight?maxRight:maxLeft;
        int track = height-start-6;
        int thumb = Math.max(12,track*track/(range+track));
        int offset = MathHelper.clamp((int)((my-start-thumb*.5)*range/Math.max(1,track-thumb)),0,range);
        if (dragRight) rightScroll=offset; else leftScroll=offset;
    }

    @Override boolean scroll(double mx, double my, double dy) {
        if (!details) flight.zoom(dy);
        else if (mx>=split) rightScroll=MathHelper.clamp(rightScroll-(int)Math.round(ROW*dy),0,maxRight);
        else leftScroll=MathHelper.clamp(leftScroll-(int)Math.round(28*dy),0,maxLeft);
        return true;
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (!details || button!=0) return super.mouseClicked(mx, my, button);
        dragRight = mx>=split;
        dragging = mx >= (dragRight?width:split)-9 && my>=(dragRight?LIST:TOP) && (dragRight?maxRight:maxLeft)>0;
        if (dragging) scrollTo(my);
        return dragging || super.mouseClicked(mx, my, button);
    }

    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
        if (button!=0) return super.mouseDragged(mx, my, button, dx, dy);
        if (!details) return flight.drag(mx,dx,dy);
        if (dragging) scrollTo(my);
        return dragging || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override public boolean mouseReleased(double mx,double my,int button) {
        boolean handled=dragging;
        dragging=false;
        return handled || super.mouseReleased(mx, my, button);
    }

    private void text(String value,int x,int y,int color) {
        var c = context;
        c.drawText(textRenderer,value,x,y,color,false);
    }

    private void right(String value,int x,int y,int color) {
        text(value,x-textRenderer.getWidth(value),y,color);
    }

    private void fit(String value,int x,int y,int room,int color) {
        var c = context;
        MmmUi.drawTextWithin(c,textRenderer,value,x,y,room,color,false);
    }

    private void big(String value,int x,int y,int room,float max,int color) {
        float size=Math.min(max,room/(float)Math.max(1,textRenderer.getWidth(value)));
        if (size > 0) FlightTexture.scaled(context, value, x, y, size, color);
    }

    private static String number(long count) { return String.format(Locale.US,"%,d",count); }

    private static final String[] NOTES = {
                "Mining without an observed multi-tick break, including a short interval after an accepted harvest.",
                "Breaking a block that needs more than one tick with your current tool and effects.",
                "Movement without mining. This can include falling or knockback.",
                "Inventory or container open during unpaused Session IGT.",
                "Other menu or chat open during unpaused Session IGT.",
                "No mining, movement or menu activity observed. This does not necessarily mean AFK.",
                "Older session time and gaps longer than 250ms cannot be classified reliably. Pauses are excluded."
        };
    @Override
    public void close()
    {
        if (details && flight != null)
        {
            details = false;
            flight.finish();
            init();
            return;
        }
        MinecraftClient.getInstance().setScreen(this.parent);
    }

    @Override
    public void removed()
    {
        if (flight != null) flight.close();
        super.removed();
    }

    @Override
    public boolean shouldPause()
    {
        return MmmUi.shouldPauseGame();
    }

    private void ensureCursorVisible()
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.mouse != null)
        {
            client.mouse.unlockCursor();
        }
    }

    private void buildBreakdownEntries()
    {
        this.allEntries.clear();
        for (Map.Entry<String, Long> entry : MiningStats.getSortedBreakdown(this.session).entrySet())
        {
            String blockId = entry.getKey();
            this.allEntries.add(new BlockBreakdownEntry(blockId, getCachedBlockName(blockId), entry.getValue(), getCachedIcon(blockId)));
        }
        this.allEntries.sort(Comparator.comparingLong(BlockBreakdownEntry::count).reversed().thenComparing(BlockBreakdownEntry::name));
    }

    private void refreshFilteredEntries()
    {
        this.filteredEntries.clear();
        String query = this.searchField == null ? "" : this.searchField.getText().trim().toLowerCase(Locale.ROOT);
        for (BlockBreakdownEntry entry : this.allEntries)
        {
            if (query.isBlank() || entry.searchName().contains(query))
            {
                this.filteredEntries.add(entry);
            }
        }
        rightScroll = 0;
        maxRight = Math.max(0, filteredEntries.size()*ROW + LIST + 6 - height);
    }

    private String buildShareText()
    {
        StringBuilder builder = new StringBuilder();
        builder.append(this.heading).append('\n');
        builder.append("World/Server: ").append(this.worldName).append('\n');
        builder.append("Total Mined: ").append(UiFormat.formatBlocks(this.session.totalBlocks)).append('\n');
        builder.append("Session IGT: ").append(formatClock(this.session.getActiveDurationMs())).append('\n');
        builder.append("Session Time: ").append(formatClock(this.session.getWallDurationMs())).append('\n');
        builder.append("Average Rate: ").append(UiFormat.formatBlocksPerHour(this.session.getAverageBlocksPerHour())).append('\n');
        builder.append("Best Hour: ").append(UiFormat.formatBlocks(this.session.getBestHourBlocks())).append(" blocks\n");
        builder.append("Best Streak: ").append(this.session.bestStreakSeconds).append("s\n");

        MiningStats.GoalProgress dailyGoal = MiningStats.getDailyGoalProgress();
        if (FlightRecorder.current(session) && dailyGoal.enabled())
        {
            builder.append(dailyGoal.label()).append(": ").append(UiFormat.formatProgress(dailyGoal.current(), dailyGoal.target())).append(" (").append(UiFormat.formatGoalPercent(dailyGoal)).append(")\n");
        }

        for (BlockBreakdownEntry entry : this.allEntries)
        {
            builder.append(entry.name()).append(": ").append(entry.count()).append('\n');
        }
        return builder.toString().trim();
    }

    private String formatClock(long durationMs)
    {
        long totalSeconds = Math.max(0L, durationMs / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        return String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }

    private String formatGraphTimeLabel(long totalSeconds)
    {
        if (totalSeconds < 60) return totalSeconds + "s";
        long minutes = totalSeconds / 60L;
        if (minutes < 60L)
        {
            return minutes + "m";
        }

        long hours = minutes / 60L;
        long remainingMinutes = minutes % 60L;
        if (remainingMinutes == 0L)
        {
            return hours + "h";
        }

        return hours + "h " + remainingMinutes + "m";
    }

    private String getCachedBlockName(String id)
    {
        return NAME_CACHE.computeIfAbsent(id, key -> SummaryScreen.resolveBlock(key).getName().getString());
    }

    private ItemStack getCachedIcon(String id)
    {
        ItemStack cached = ICON_CACHE.get(id);
        if (cached != null)
        {
            return cached.copy();
        }

        Block block = SummaryScreen.resolveBlock(id);
        Item item = block.asItem();
        ItemStack stack = item == Items.AIR ? new ItemStack(Blocks.STONE) : new ItemStack(item);
        ICON_CACHE.put(id, stack.copy());
        return stack;
    }

    static String resolveWorldName()
    {
        MinecraftClient client = MinecraftClient.getInstance();
        WorldSessionContext.update(client);
        return WorldSessionContext.getCurrentWorldName();
    }

    private record BlockBreakdownEntry(String id, String name, long count, ItemStack icon)
    {
        private String share(long total) {
            return String.format(Locale.US,"%.1f%%",100.0*count/Math.max(1,total));
        }

        private String searchName()
        {
            return this.name.toLowerCase(Locale.ROOT);
        }
    }

}
