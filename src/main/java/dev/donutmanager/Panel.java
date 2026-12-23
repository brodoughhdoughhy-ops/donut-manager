package dev.donutmanager;

import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class Panel extends Screen {
    private static int tab;
    private int left, top;

    Panel() { super(Component.literal("Donut Manager")); }

    private void button(String label, int x, int y, int w, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> {
            action.run();
            rebuildWidgets();
        }).bounds(left + x, top + y, w, 20).build());
    }

    private void field(int x, int y, int w, String value, Consumer<String> save) {
        EditBox box = new EditBox(font, left + x, top + y, w, 18, Component.literal("input"));
        box.setMaxLength(40);
        box.setValue(value);
        box.setResponder(save);
        addRenderableWidget(box);
    }

    @Override
    protected void init() {
        left = width / 2 - 160;
        top = height / 2 - 110;
        String[] tabs = {"Money", "Auction", "Giveaway"};
        for (int i = 0; i < tabs.length; i++) {
            int n = i;
            button((tab == i ? "> " : "") + tabs[i], 6, 26 + i * 24, 66, () -> tab = n);
        }
        if (tab == 1) {
            field(130, 30, 180, State.item, v -> State.item = v);
            field(130, 54, 50, State.seconds, v -> State.seconds = v);
            button("Start", 190, 53, 55, State::startAuction);
            button("Stop", 250, 53, 60, () -> { if (State.auctionEnd > 0) State.auctionEnd = 1; });
            button("Refund next loser", 190, 190, 120, () -> { if (State.auctionEnd == 0) State.refundNext(); });
        } else if (tab == 2) {
            field(130, 30, 110, State.channel, v -> State.channel = v);
            button("Connect", 250, 29, 60, () -> Twitch.connect(State.channel));
            field(130, 54, 80, State.keyword, v -> State.keyword = v);
            field(260, 54, 50, State.prize, v -> State.prize = v);
            button("Open", 84, 98, 70, State::openGiveaway);
            button("Draw / reroll", 160, 98, 90, State::draw);
            if (State.winner != null && !State.doubled && State.prizeAmount > 0)
                button("Double It", 84, 170, 110, State::doubleIt);
            if (State.winnerMcName != null && State.prizeAmount > 0)
                button("Pay winner", 200, 170, 110, State::payWinner);
        }
    }

    @Override
    public void tick() {
        if (State.dirty) {
            State.dirty = false;
            rebuildWidgets();
        }
    }

    private void text(GuiGraphicsExtractor g, String s, int x, int y, int color) {
        g.text(font, s, left + x, top + y, color);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int white = 0xFFEEEEEE, orange = 0xFFFF9A1F, yellow = 0xFFFFD83D;
        g.fill(left, top, left + 320, top + 220, 0xF0141414);
        g.fill(left, top, left + 320, top + 20, 0xFF232323);
        g.fill(left, top + 20, left + 320, top + 22, orange);
        text(g, "DONUT MANAGER", 8, 6, yellow);
        if (tab == 0) {
            text(g, "Balance: $" + State.balance, 84, 30, yellow);
            text(g, "In: $" + State.moneyIn + "   Out: $" + State.moneyOut, 84, 44, white);
            text(g, "Profit: $" + (State.moneyIn - State.moneyOut), 84, 56, orange);
            text(g, "Run /bal to sync", 84, 68, white);
            int y = 86;
            for (String line : State.history) { text(g, line, 84, y, white); y += 12; }
        } else if (tab == 1) {
            text(g, "Item", 84, 35, white);
            text(g, "Secs", 84, 59, white);
            long secs = State.auctionEnd == 0 ? 0 : Math.max(0, (State.auctionEnd - System.currentTimeMillis()) / 1000);
            text(g, State.auctionEnd == 0 ? "Not running" : "LIVE: " + secs + "s left", 84, 82, orange);
            text(g, "Top bidders", 84, 98, yellow);
            int[] y = {112};
            State.bids.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(5)
                    .forEach(e -> { text(g, e.getKey() + "  $" + e.getValue(), 84, y[0], white); y[0] += 12; });
        } else {
            text(g, "Twitch", 84, 35, white);
            text(g, "Word", 84, 59, white);
            text(g, "Prize $", 216, 59, white);
            text(g, Twitch.status, 84, 80, white);
            text(g, (State.open ? "OPEN" : "Closed") + " - entries: " + State.entries.size(), 84, 124, orange);
            if (State.winner != null) {
                text(g, "Winner: " + State.winner + "  $" + State.prizeAmount, 84, 138, yellow);
                text(g, State.winnerMcName == null ? "Waiting for their MC name in chat"
                        : "MC name: " + State.winnerMcName, 84, 152, white);
            }
        }
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
