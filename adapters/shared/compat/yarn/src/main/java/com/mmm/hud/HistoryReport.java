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
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import com.mmm.flight.FlightRecorder;

abstract class HistoryReport extends SessionScreen
{
    private static final int M = 20;
    private static final int P = 18;
    private static final int C = 12;
    private static final int BH = 20;
    private static final int RH = 34;
    private static final int SBW = 8;
    private static final int SBM = 18;
    private static final int BORDER_SOFT = MmmUi.BORDER_SOFT;
    private static final int TEXT = MmmUi.TEXT;
    private static final int MUTED = BoardEditorStyle.MUTED;
    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("dd/MM/yy  HH:mm");

    private final Screen parent;
    private ButtonWidget replay, previous, next;
    private final FlightRecorder.ShortReplay recent = FlightRecorder.latestShort();
    private SessionData lastSelected;
    private final List<SessionHistory.WorldHistory> worlds;
    private List<SessionData> sessions = List.of();
    private String worldName = "";
    private int selectedWorldIndex;
    private int selectedIndex = -1;
    private int listScroll;
    private boolean draggingList;
    HistoryReport(Screen parent)
    {
        super(SummaryScreen.literal("Session History"));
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
        setFocused(null);
        addBack(l.contentX, l.headerY);
        int right = l.contentX + l.contentWidth;
        int y = l.headerY + 1;
        if (worlds.size() > 1) {
            previous = addDrawableChild(SummaryScreen.button("<", right - 44, y, 20, BH,
                    () -> applyWorldSelection(selectedWorldIndex - 1, true)));
            next = addDrawableChild(SummaryScreen.button(">", right - 20, y, 20, BH,
                    () -> applyWorldSelection(selectedWorldIndex + 1, true)));
        }
        replay = addDrawableChild(SummaryScreen.button("Replay", right - 56, l.contentY + 5, 56, BH, () -> {
            SessionData selected = getSelected();
            if (selected != null) client.setScreen(new SummaryScreen(selected, this, worldName, "Session Summary"));
        }));
        replay.visible = false;
        if (recent != null) {
            addDrawableChild(SummaryScreen.button("Short replay", right - 140, l.contentY + 5, 80, BH,
                    () -> client.setScreen(new SummaryScreen(recent.session(), this, recent.world(), "Session Summary"))));
        }
    }

    abstract void addBack(int left, int y);
    abstract void header(int left);

    @Override void renderReport(int mouseX, int mouseY, float delta) {
        ensureCursorVisible();
        Layout l = layout();
        header(l.contentX);
        if (lastSelected != getSelected()) {
            lastSelected = getSelected();
            replay.visible = lastSelected != null && FlightRecorder.available(lastSelected);
        }
        String label = worldName;
        if (worlds.size() > 1) {
            previous.active = selectedWorldIndex > 0;
            next.active = selectedWorldIndex + 1 < worlds.size();
            label = (selectedWorldIndex + 1) + "/" + worlds.size() + "  " + label;
        }
        MmmUi.drawTextWithin(context, textRenderer, label, l.contentX, l.headerY + 7,
                l.contentWidth - (worlds.size() > 1 ? 50 : 0), TEXT, false);
        drawList(l, mouseX, mouseY);
        widgets(mouseX, mouseY, delta);
    }

    @Override boolean scroll(double x, double y, double amount) {
        if (!isInList(x, y) || amount == 0) return false;
        setListScroll(listScroll + (amount < 0 ? 1 : -1));
        return true;
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && isInList(x, y)) {
            if (isOverListBar(x, y)) {
                draggingList = true;
                dragList(y);
                return true;
            }
            Layout l = layout();
            int offset = (int)y - l.contentY - 50;
            int row = offset / RH;
            if (x < l.contentX + l.contentWidth - C - SBW - 6 && offset >= 0 && offset % RH < RH - 4
                    && row < getVisibleRows(l) && listScroll + row < sessions.size()) {
                selectedIndex = listScroll + row;
                openDetails();
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    private void openDetails() {
        SessionData selected = getSelected();
        if (selected == null) return;
        playClick();
        client.setScreen(new SummaryScreen(selected, this, worldName));
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!draggingList) return super.mouseDragged(x, y, button, dx, dy);
        dragList(y);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0) draggingList = false;
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        switch (key) {
            case 256 -> close();
            case 264 -> moveSelection(1);
            case 265 -> moveSelection(-1);
            case 257, 335 -> {
                if (getFocused() != null || getSelected() == null) return super.keyPressed(key, scan, modifiers);
                openDetails();
            }
            default -> { return super.keyPressed(key, scan, modifiers); }
        }
        return true;
    }

    @Override public void close(){ MinecraftClient.getInstance().setScreen(this.parent); }
    @Override public boolean shouldPause(){ return MmmUi.shouldPauseGame(); }

    private void ensureCursorVisible(){ MinecraftClient client=MinecraftClient.getInstance(); if(client!=null&&client.mouse!=null) client.mouse.unlockCursor(); }

    private int resolveInitialWorldIndex()
    {
        String currentWorldId = SessionHistory.getCurrentWorldId();
        if (currentWorldId == null || currentWorldId.isBlank())
        {
            currentWorldId = WorldSessionContext.getCurrentWorldId();
        }

        for (int i = 0; i < this.worlds.size(); i++)
        {
            if (this.worlds.get(i).worldId().equals(currentWorldId))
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

    private void drawList(Layout l, int mouseX, int mouseY)
    {
        context.fill(l.contentX, l.contentY, l.contentX + l.contentWidth, l.contentY + 1, BORDER_SOFT);
        MmmUi.drawTextWithin(context, this.textRenderer, "Runs (" + sessions.size() + ")", l.contentX + C, l.contentY + 11, l.contentWidth - C - 144, TEXT, false);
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
            int fill = index == selectedIndex ? MmmUi.rowSelected() : hovered ? MmmUi.rowHover() : MmmUi.CARD;
            context.fill(x + 4, rowY, x + viewportWidth - 4, rowY + RH - 4, fill);
            MmmUi.drawTextRightWithin(context, textRenderer, "Full details >", x + viewportWidth - 12, rowY + 6, 80, MUTED, false);
            MmmUi.drawTextWithin(context, this.textRenderer, "#" + (index + 1) + "  " + DATE_FMT.format(new Date(session.startTimeMs)), x + 12, rowY + 6, viewportWidth - 108, TEXT, false);
            MmmUi.drawTextWithin(context, this.textRenderer, UiFormat.formatCompact(session.totalBlocks) + " blocks  |  IGT " + session.getDurationString() + "  |  Time " + session.getWallDurationString(), x + 12, rowY + 19, viewportWidth - 24, MUTED, false);
        }
        context.disableScissor();
        drawListBar(x + width - SBW, y, height, visibleRows);
    }

    private void drawListBar(int x, int y, int h, int visible) {
        int max = sessions.size() - visible;
        if (max <= 0) return;
        int thumb = getListThumb(h, visible);
        int top = y + getListOffset(h, thumb, max);
        context.fill(x, y, x + SBW, y + h, MmmUi.SCROLLBAR_TRACK);
        context.fill(x + 1, top, x + SBW - 1, top + thumb, MmmUi.scrollbarThumb());
    }
    private int getVisibleRows(Layout l){ return Math.max(1, (l.contentHeight - 68) / RH); }
    private boolean isInList(double mx,double my){ Layout l=layout(); return mx>=l.contentX+C&&mx<=l.contentX+l.contentWidth-C&&my>=l.contentY+44&&my<=l.contentY+l.contentHeight-12; }
    private boolean isOverListBar(double mx,double my){ Layout l=layout(); int x=l.contentX+l.contentWidth-C-SBW,y=l.contentY+44,h=l.contentHeight-56; return mx>=x&&mx<=x+SBW&&my>=y&&my<=y+h; }
    private void dragList(double mouseY){ Layout l=layout(); int vis=getVisibleRows(l), max=Math.max(0,this.sessions.size()-vis); if(max<=0){this.listScroll=0; return;} int y=l.contentY+44,h=l.contentHeight-56,th=getListThumb(h,vis), travel=Math.max(1,h-th); double n=Math.max(0.0D, Math.min(1.0D, ((mouseY-th/2.0D)-y)/travel)); setListScroll((int)Math.round(n*max)); }
    private int getListThumb(int h,int vis){ if(this.sessions.isEmpty()) return h; int th=(int)Math.round((vis/(double)this.sessions.size())*h); return Math.max(SBM, Math.min(h, th)); }
    private int getListOffset(int h,int th,int max){ return max<=0?0:(int)Math.round((this.listScroll/(double)max)*(h-th)); }
    private void moveSelection(int delta){ if(this.sessions.isEmpty()) return; int prev=this.selectedIndex; this.selectedIndex=Math.max(0, Math.min(this.sessions.size()-1, this.selectedIndex+delta)); Layout l=layout(); int vis=getVisibleRows(l); if(this.selectedIndex<this.listScroll) this.listScroll=this.selectedIndex; else if(this.selectedIndex>=this.listScroll+vis) this.listScroll=this.selectedIndex-vis+1; if(this.selectedIndex!=prev){ playClick(); } }
    private void setListScroll(int offset){ Layout l=layout(); int max=Math.max(0,this.sessions.size()-getVisibleRows(l)); this.listScroll=Math.max(0,Math.min(max,offset)); }
    private void playClick(){ MinecraftClient client=MinecraftClient.getInstance(); if(client!=null&&client.getSoundManager()!=null) client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK,1.0F)); }
    private SessionData getSelected(){ return this.selectedIndex>=0&&this.selectedIndex<this.sessions.size()?this.sessions.get(this.selectedIndex):null; }
    private Layout layout() {
        boolean compact = height < 400 || MmmUi.contentWidth(width) < 540;
        int padding = compact ? 8 : P;
        int topY = MmmUi.TOP_BAR_HEIGHT + 10;
        int panelWidth = Math.min(720, MmmUi.contentWidth(width) - M);
        int panelHeight = Math.min(560, height - topY - 12);
        int panelX = MmmUi.centerContentX(width, panelWidth);
        int headerY = topY + Math.max(0, (height - topY - 12 - panelHeight) / 2) + padding;
        return new Layout(panelX + padding, panelWidth - 2 * padding,
                headerY, headerY + 28, panelHeight - 2 * padding - 28);
    }

    private record Layout(int contentX, int contentWidth, int headerY, int contentY, int contentHeight) {}
}
