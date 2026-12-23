package dev.donutmanager;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.regex.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/** All money, auction and giveaway logic. Runs on the client thread. */
public class State {
    static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("donutmanager");
    static long balance, moneyIn, moneyOut;
    static boolean dirty;
    static final Deque<String> history = new ArrayDeque<>();

    // Message formats are GUESSES. Edit config/donutmanager/patterns.properties to match the server.
    // Each starts with ^ so a player typing the same words in chat doesn't count.
    static final Properties patterns = new Properties();
    static void defaults() {
        patterns.setProperty("received", "^(?<name>\\.?\\w+) paid you \\$(?<amt>[\\d.,]+[KMBT]?)\\.?$");
        patterns.setProperty("sent", "^You paid (?<name>\\.?\\w+) \\$(?<amt>[\\d.,]+[KMBT]?)\\.?$");
        patterns.setProperty("bought", "^You bought (?<name>.+) for \\$(?<amt>[\\d.,]+[KMBT]?)\\.?$");
        patterns.setProperty("sold", "^(?<name>\\.?\\w+) bought your .+ for \\$(?<amt>[\\d.,]+[KMBT]?)\\.?$");
        patterns.setProperty("balance", "^You have \\$(?<amt>[\\d.,]+[KMBT]?)\\.?$");
    }

    static void load() {
        defaults();
        try {
            Files.createDirectories(DIR);
            Path p = DIR.resolve("patterns.properties");
            if (Files.exists(p)) {
                try (var r = Files.newBufferedReader(p)) { patterns.load(r); }
            } else {
                try (var w = Files.newBufferedWriter(p)) { patterns.store(w, "Chat formats"); }
            }
            Path s = DIR.resolve("save.txt");
            if (Files.exists(s)) {
                String[] v = Files.readString(s).trim().split(",");
                balance = Long.parseLong(v[0]);
                moneyIn = Long.parseLong(v[1]);
                moneyOut = Long.parseLong(v[2]);
            }
        } catch (IOException | RuntimeException e) {
            log("Could not load save: " + e.getMessage());
        }
    }

    static void log(String line) {
        history.addFirst(line);
        while (history.size() > 8) history.removeLast();
        try {
            Files.writeString(DIR.resolve("history.log"), java.time.LocalDateTime.now() + " " + line + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            Files.writeString(DIR.resolve("save.txt"), balance + "," + moneyIn + "," + moneyOut);
        } catch (IOException ignored) { }
        dirty = true;
    }

    static long parse(String text) {
        String t = text.trim().toUpperCase(Locale.ROOT).replace(",", "").replace("$", "");
        if (t.isEmpty()) return 0;
        int i = "KMBT".indexOf(t.charAt(t.length() - 1));
        if (i >= 0) t = t.substring(0, t.length() - 1);
        try {
            return Math.max(0, new BigDecimal(t).movePointRight((i + 1) * 3).longValue());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static void onServerMessage(String msg) {
        for (String type : new String[] {"received", "sent", "bought", "sold", "balance"}) {
            Matcher m;
            try {
                m = Pattern.compile(patterns.getProperty(type)).matcher(msg);
                if (!m.find()) continue;
            } catch (PatternSyntaxException e) {
                continue;
            }
            long amt = parse(m.group("amt"));
            if (type.equals("balance")) {
                balance = amt;
            } else if (type.equals("received") || type.equals("sold")) {
                balance += amt;
                moneyIn += amt;
                if (type.equals("received") && auctionEnd > 0) bids.merge(m.group("name"), amt, Long::sum);
            } else {
                balance -= amt;
                moneyOut += amt;
            }
            log(type + " $" + amt + (type.equals("balance") ? "" : " " + m.group("name")));
            return;
        }
    }

    static void pay(String name, long amount) {
        var player = Minecraft.getInstance().player;
        if (player != null && amount > 0) player.connection.sendCommand("pay " + name + " " + amount);
    }

    // ---- Auction: bids are payments received while it runs ----
    static final Map<String, Long> bids = new LinkedHashMap<>();
    static long auctionEnd;
    static String item = "", seconds = "60";

    static void startAuction() {
        if (!bids.isEmpty() && auctionEnd == 0 && bids.size() > 1) {
            log("Refund the other bidders first");
            return;
        }
        bids.clear();
        auctionEnd = System.currentTimeMillis() + Math.max(10, parse(seconds)) * 1000;
        dirty = true;
    }

    static String leader() {
        return bids.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    /** Refunds one losing bidder per click, so the server's command cooldown isn't hit. */
    static void refundNext() {
        String top = leader();
        for (var it = bids.entrySet().iterator(); it.hasNext();) {
            var e = it.next();
            if (e.getKey().equals(top)) continue;
            pay(e.getKey(), e.getValue());
            it.remove();
            break;
        }
        dirty = true;
    }

    // ---- Giveaway: free entry from Twitch chat ----
    static final Set<String> entries = new LinkedHashSet<>();
    static final SecureRandom random = new SecureRandom();
    static boolean open, doubled;
    static String keyword = "!join", prize = "1M", channel = "", winner, winnerMcName;

    static void onTwitch(String user, String text) {
        if (open && text.trim().equalsIgnoreCase(keyword.trim())) entries.add(user);
        if (user.equals(winner) && winnerMcName == null && text.trim().matches("\\.?\\w{3,16}")) {
            winnerMcName = text.trim();
            dirty = true;
        }
    }

    static long prizeAmount;

    static void openGiveaway() {
        entries.clear();
        winner = winnerMcName = null;
        doubled = false;
        open = true;
        dirty = true;
    }

    static void draw() {
        if (entries.isEmpty()) return;
        List<String> list = new ArrayList<>(entries);
        winner = list.get(random.nextInt(list.size()));
        entries.remove(winner); // a reroll picks someone else
        winnerMcName = null;
        doubled = false;
        open = false;
        prizeAmount = parse(prize);
        log("Giveaway winner: " + winner);
    }

    /** Fair 50/50, once per winner. A miss keeps the original prize. */
    static void doubleIt() {
        if (winner == null || doubled) return;
        doubled = true;
        boolean hit = random.nextBoolean();
        if (hit) prizeAmount *= 2;
        log("Double It for " + winner + (hit ? ": HIT" : ": miss, keeps prize"));
    }

    static void payWinner() {
        if (winnerMcName == null || prizeAmount <= 0) return;
        pay(winnerMcName, prizeAmount);
        prizeAmount = 0;
        dirty = true;
    }

    static void tick() {
        if (auctionEnd > 0 && System.currentTimeMillis() >= auctionEnd) {
            auctionEnd = 0;
            log("Auction over. Winner: " + (leader() == null ? "no bids" : leader()));
        }
    }
}
