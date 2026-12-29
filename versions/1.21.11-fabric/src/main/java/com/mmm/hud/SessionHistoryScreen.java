package com.mmm.hud;

import com.mmm.ui.BoardEditorStyle;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import com.mmm.storage.SessionData;
import com.mmm.storage.SessionHistory;
import com.mmm.storage.WorldSessionContext;
import com.mmm.ui.MmmUi;
import com.mmm.util.UiFormat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

public class SessionHistoryScreen extends com.mmm.ui.CompatScreen
{
    private static final int M = 20;
    private static final int P = 18;
    private static final int C = 12;
    private static final int BH = 20;
    private static final int RH = 34;
    private static final int TH = 22;
    private static final int SBW = 8;
    private static final int SBM = 18;
    private static final int BORDER_SOFT = MmmUi.BORDER_SOFT;
    private static final int TEXT = MmmUi.TEXT;
    private static final int MUTED = BoardEditorStyle.MUTED;
    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("dd/MM/yy  HH:mm");

    private final Screen parent;
    private ButtonWidget replay;
    private final com.mmm.flight.FlightRecorder.ShortReplay recent = com.mmm.flight.FlightRecorder.latestShort();
    private SessionData lastSelected;
    private final List<SessionHistory.WorldHistory> worlds;
    private List<SessionData> sessions = List.of();
    private String worldName = "";
    private int selectedWorldIndex;
    private int selectedIndex = -1;
    private int listScroll;
    private boolean draggingList;
    public SessionHistoryScreen(Screen parent)
    {
        super(Text.literal("Session History"));
        this.parent = parent;
        this.worlds = SessionHistory.getWorldHistories();
        applyWorldSelection(resolveInitialWorldIndex(), false);
    }

    @Override
    protected void init()
    {
        this.clearChildren();
        ensureCursorVisible();
        Layout l = layout();
        draggingList = false;
        lastSelected = null;
        replay = addDrawableChild(ButtonWidget.builder(Text.literal("Replay"), button -> {
            SessionData selected = getSelected();
            if (selected != null) client.setScreen(new SummaryScreen(selected,this,worldName,"Session Summary"));
        }).dimensions(l.panelRight-134,l.headerY-2,56,BH).build());
        replay.visible = false;
        if (recent != null) {
            addDrawableChild(ButtonWidget.builder(Text.literal("Short replay"), button ->
                client.setScreen(new SummaryScreen(recent.session(),this,recent.world(),"Session Summary")))
                .dimensions(l.panelRight-218,l.headerY-2,80,BH).build());
        }
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Back"), button -> close()).dimensions(l.panelRight - 74, l.headerY - 2, 64, BH).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta)
    {
        ensureCursorVisible();
        Layout l = layout();
        MmmUi.backdrop(context, this.width, this.height);
        MmmUi.boardHeader(context, textRenderer, this.width, l.contentX, "Tools / History");
        if (lastSelected != getSelected()) {
            lastSelected = getSelected();
            replay.visible = lastSelected != null && com.mmm.flight.FlightRecorder.available(lastSelected);
        }
        int room = l.contentWidth - (recent!=null ? 224 : replay.visible ? 140 : 80);
        if (room > 12) MmmUi.drawTextWithin(context, textRenderer, worldName + "  /  " + sessions.size() + " runs", l.contentX, l.headerY, room, BoardEditorStyle.MUTED, false);
        drawWorldTabs(context, l, mouseX, mouseY);
        drawList(context, l, mouseX, mouseY);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount)
    {
        if (isInList(mouseX, mouseY))
        {
            setListScroll(this.listScroll + (verticalAmount < 0 ? 1 : -1));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button)
    {
        int worldTab = getHoveredWorldTab(mouseX, mouseY);
        if (button == 0 && worldTab >= 0)
        {
            applyWorldSelection(worldTab, true);
            return true;
        }

        if (button == 0 && isOverListBar(mouseX, mouseY))
        {
            this.draggingList = true;
            dragList(mouseY);
            return true;
        }
        if (button != 0) return false;
        Layout l = layout();
        int listX = l.contentX + C;
        int listY = l.contentY + 44;
        int listWidth = l.contentWidth - C * 2 - SBW - 6;
        int drawY = listY + 6;
        int visibleRows = getVisibleRows(l);
        for (int row = 0; row < visibleRows; row++)
        {
            int index = this.listScroll + row;
            if (index >= this.sessions.size()) break;
            int rowY = drawY + row * RH;
            if (mouseX >= listX && mouseX <= listX + listWidth && mouseY >= rowY && mouseY <= rowY + RH - 4)
            {
                selectedIndex = index;
                openDetails();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void openDetails() {
        SessionData selected = getSelected();
        if (selected == null) return;
        playClick();
        client.setScreen(new SummaryScreen(selected, this, worldName));
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!draggingList) return false;
        dragList(y);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0) draggingList = false;
        return false;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        switch (key) {
            case 256 -> close();
            case 264 -> moveSelection(1);
            case 265 -> moveSelection(-1);
            case 257, 335 -> {
                if (getFocused() != null || getSelected() == null) return false;
                openDetails();
            }
            default -> { return false; }
        }
        return true;
    }

    @Override public void close(){ MinecraftClient.getInstance().setScreen(this.parent); }
    @Override public boolean shouldPause(){ return MmmUi.shouldPauseGame(); }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta){}

    private void ensureCursorVisible(){ MinecraftClient client=MinecraftClient.getInstance(); if(client!=null&&client.mouse!=null) client.mouse.unlockCursor(); }

    private void drawWorldTabs(DrawContext context, Layout l, int mouseX, int mouseY)
    {
        if (this.worlds.isEmpty())
        {
            return;
        }

        int count = this.worlds.size();
        int gap = 4;
        int tabWidth = getWorldTabWidth(l, count, gap);
        int totalWidth = count * tabWidth + Math.max(0, count - 1) * gap;
        int x = l.contentX + Math.max(0, (l.contentWidth - totalWidth) / 2);
        int y = getWorldTabsY(l);

        for (int i = 0; i < count; i++)
        {
            SessionHistory.WorldHistory world = this.worlds.get(i);
            int tabX = x + i * (tabWidth + gap);
            boolean selected = i == this.selectedWorldIndex;
            boolean hovered = mouseX >= tabX && mouseX <= tabX + tabWidth && mouseY >= y && mouseY <= y + TH;
            MmmUi.listRow(context, tabX, y, tabWidth, TH, selected, hovered);

            String label = truncate(world.displayName(), tabWidth - 14);
            int color = selected ? TEXT : MUTED;
            context.drawText(this.textRenderer, Text.literal(label), tabX + Math.max(5, (tabWidth - this.textRenderer.getWidth(label)) / 2), y + 7, color, false);
        }
    }

    private int getHoveredWorldTab(double mouseX, double mouseY)
    {
        if (this.worlds.isEmpty())
        {
            return -1;
        }

        Layout l = layout();
        int count = this.worlds.size();
        int gap = 4;
        int tabWidth = getWorldTabWidth(l, count, gap);
        int totalWidth = count * tabWidth + Math.max(0, count - 1) * gap;
        int x = l.contentX + Math.max(0, (l.contentWidth - totalWidth) / 2);
        int y = getWorldTabsY(l);
        if (mouseY < y || mouseY > y + TH)
        {
            return -1;
        }

        for (int i = 0; i < count; i++)
        {
            int tabX = x + i * (tabWidth + gap);
            if (mouseX >= tabX && mouseX <= tabX + tabWidth)
            {
                return i;
            }
        }
        return -1;
    }

    private int getWorldTabWidth(Layout l, int count, int gap)
    {
        return Math.max(48, Math.min(150, (l.contentWidth - Math.max(0, count - 1) * gap) / Math.max(1, count)));
    }

    private int getWorldTabsY(Layout l)
    {
        return l.headerY + 18;
    }

    private int resolveInitialWorldIndex()
    {
        String currentWorldId = SessionHistory.getCurrentWorldId();
        if (currentWorldId == null || currentWorldId.isBlank())
        {
            currentWorldId = WorldSessionContext.getCurrentWorldId();
        }

        for (int i = 0; i < this.worlds.size(); i++)
        {
            if (currentWorldId.equals(this.worlds.get(i).worldId()))
            {
                return i;
            }
        }
        return 0;
    }

    private void applyWorldSelection(int index, boolean playSound)
    {
        if (this.worlds.isEmpty())
        {
            this.sessions = newestFirst(SessionHistory.getHistory());
            this.worldName = WorldSessionContext.getCurrentWorldName();
        }
        else
        {
            this.selectedWorldIndex = Math.max(0, Math.min(this.worlds.size() - 1, index));
            SessionHistory.WorldHistory world = this.worlds.get(this.selectedWorldIndex);
            this.sessions = newestFirst(world.sessions());
            this.worldName = world.displayName();
        }

        this.selectedIndex = this.sessions.isEmpty() ? -1 : 0;
        this.listScroll = 0;
        if (playSound)
        {
            playClick();
        }
    }

    private static List<SessionData> newestFirst(List<SessionData> source)
    {
        List<SessionData> sorted = new ArrayList<>(source);
        sorted.sort(Comparator.comparingLong((SessionData session) -> session.startTimeMs).reversed());
        return sorted;
    }

    private void drawList(DrawContext context, Layout l, int mouseX, int mouseY)
    {
        MmmUi.sectionRule(context, l.contentX, l.contentY, l.contentWidth);
        MmmUi.drawTextWithin(context, this.textRenderer, "Runs", l.contentX + C, l.contentY + 10, l.contentWidth - C * 2, TEXT, false);
        int x = l.contentX + C;
        int y = l.contentY + 44;
        int width = l.contentWidth - C * 2;
        int height = l.contentHeight - 56;
        int viewportWidth = width - SBW - 6;

        if (this.sessions.isEmpty()) { MmmUi.wrappedText(context, textRenderer, "No saved runs for this world.", x + 6, y + 4, Math.max(1, width - 12), MUTED); return; }
        int visibleRows = getVisibleRows(l);
        this.listScroll = Math.max(0, Math.min(this.listScroll, Math.max(0, this.sessions.size() - visibleRows)));
        context.enableScissor(x, y, x + viewportWidth, y + height);
        int drawY = y + 6;
        for (int row = 0; row < visibleRows; row++)
        {
            int index = this.listScroll + row; if (index >= this.sessions.size()) break;
            SessionData session = this.sessions.get(index);
            int rowY = drawY + row * RH;
            boolean hovered = mouseX >= x && mouseX <= x + viewportWidth && mouseY >= rowY && mouseY <= rowY + RH - 4;
            MmmUi.listRow(context, x + 4, rowY, viewportWidth - 8, RH - 4, index == this.selectedIndex, hovered);
            MmmUi.drawTextRightWithin(context, textRenderer, "Full details >", x + viewportWidth - 12, rowY + 6, 80, MUTED, false);
            MmmUi.drawTextWithin(context, this.textRenderer, "#" + (index + 1) + "  " + DATE_FMT.format(new Date(session.startTimeMs)), x + 12, rowY + 6, viewportWidth - 108, TEXT, false);
            MmmUi.drawTextWithin(context, this.textRenderer, UiFormat.formatCompact(session.totalBlocks) + " blocks  |  IGT " + session.getDurationString() + "  |  Time " + session.getWallDurationString(), x + 12, rowY + 19, viewportWidth - 24, MUTED, false);
        }
        context.disableScissor();
        drawListBar(context, x + width - SBW, y, height, mouseX, mouseY, visibleRows);
    }

    private void drawListBar(DrawContext c,int x,int y,int h,int mx,int my,int vis){ int max=Math.max(0,this.sessions.size()-vis); if(max<=0) return; int th=getListThumb(h,vis), ty=y+getListOffset(h,th,max); c.fill(x,y,x+SBW,y+h,MmmUi.SCROLLBAR_TRACK); com.mmm.ui.MmmUi.drawBorder(c, x,y,SBW,h,BORDER_SOFT); c.fill(x+1,ty,x+SBW-1,ty+th,MmmUi.scrollbarThumb()); }
    private int getVisibleRows(Layout l){ return Math.max(1, (l.contentHeight - 68) / RH); }
    private boolean isInList(double mx,double my){ Layout l=layout(); return mx>=l.contentX+C&&mx<=l.contentX+l.contentWidth-C&&my>=l.contentY+44&&my<=l.contentY+l.contentHeight-12; }
    private boolean isOverListBar(double mx,double my){ Layout l=layout(); int x=l.contentX+l.contentWidth-C-SBW,y=l.contentY+44,h=l.contentHeight-56; return mx>=x&&mx<=x+SBW&&my>=y&&my<=y+h; }
    private void dragList(double mouseY){ Layout l=layout(); int vis=getVisibleRows(l), max=Math.max(0,this.sessions.size()-vis); if(max<=0){this.listScroll=0; return;} int y=l.contentY+44,h=l.contentHeight-56,th=getListThumb(h,vis), travel=Math.max(1,h-th); double n=Math.max(0.0D, Math.min(1.0D, ((mouseY-th/2.0D)-y)/travel)); setListScroll((int)Math.round(n*max)); }
    private int getListThumb(int h,int vis){ if(this.sessions.isEmpty()) return h; int th=(int)Math.round((vis/(double)this.sessions.size())*h); return Math.max(SBM, Math.min(h, th)); }
    private int getListOffset(int h,int th,int max){ return max<=0?0:(int)Math.round((this.listScroll/(double)max)*(h-th)); }
    private void moveSelection(int delta){ if(this.sessions.isEmpty()) return; int prev=this.selectedIndex; this.selectedIndex=Math.max(0, Math.min(this.sessions.size()-1, this.selectedIndex+delta)); Layout l=layout(); int vis=getVisibleRows(l); if(this.selectedIndex<this.listScroll) this.listScroll=this.selectedIndex; else if(this.selectedIndex>=this.listScroll+vis) this.listScroll=this.selectedIndex-vis+1; if(this.selectedIndex!=prev){ playClick(); } }
    private void setListScroll(int offset){ Layout l=layout(); int max=Math.max(0,this.sessions.size()-getVisibleRows(l)); this.listScroll=Math.max(0,Math.min(max,offset)); }
    private void playClick(){ MinecraftClient client=MinecraftClient.getInstance(); if(client!=null&&client.getSoundManager()!=null) client.getSoundManager().play(PositionedSoundInstance.ui(SoundEvents.UI_BUTTON_CLICK,1.0F)); }
    private SessionData getSelected(){ return this.selectedIndex>=0&&this.selectedIndex<this.sessions.size()?this.sessions.get(this.selectedIndex):null; }
    private String truncate(String value,int maxWidth){ return MmmUi.truncate(this.textRenderer, value, maxWidth); }
    private Layout layout() {
        boolean compact = height < 400 || MmmUi.contentWidth(width) < 540;
        int padding = compact ? 8 : P;
        int topY = MmmUi.TOP_BAR_HEIGHT + 10;
        int panelWidth = Math.min(720, MmmUi.contentWidth(width) - M);
        int panelHeight = Math.min(560, height - topY - 12);
        int panelX = MmmUi.centerContentX(width, panelWidth);
        int headerY = topY + Math.max(0, (height - topY - 12 - panelHeight) / 2) + padding;
        return new Layout(panelX + panelWidth, panelX + padding, panelWidth - 2 * padding,
                headerY, headerY + 46, panelHeight - 2 * padding - 46);
    }

    private record Layout(int panelRight, int contentX, int contentWidth, int headerY, int contentY, int contentHeight) {}
}
