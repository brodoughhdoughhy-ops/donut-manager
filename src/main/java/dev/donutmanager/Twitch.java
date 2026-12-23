package dev.donutmanager;

import java.io.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.SSLSocketFactory;
import net.minecraft.client.Minecraft;

/** Read-only anonymous Twitch chat. No password or token needed. */
public class Twitch {
    private static volatile java.net.Socket socket;
    static volatile String status = "Not connected";

    static void connect(String channel) {
        String name = channel.trim().toLowerCase().replace("#", "");
        if (!name.matches("\\w+")) return;
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
        status = "Connecting...";
        Thread t = new Thread(() -> {
            try (var s = SSLSocketFactory.getDefault().createSocket("irc.chat.twitch.tv", 6697)) {
                socket = s;
                var in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                var out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
                out.print("NICK justinfan48213\r\nJOIN #" + name + "\r\n");
                out.flush();
                status = "Connected to " + name;
                String line;
                while ((line = in.readLine()) != null) {
                    if (line.startsWith("PING")) {
                        out.print("PONG :tmi.twitch.tv\r\n");
                        out.flush();
                        continue;
                    }
                    int msg = line.indexOf(" PRIVMSG #");
                    int bang = line.indexOf('!');
                    int colon = msg < 0 ? -1 : line.indexOf(" :", msg);
                    if (colon < 0 || bang < 1) continue;
                    String user = line.substring(1, bang), text = line.substring(colon + 2);
                    Minecraft.getInstance().execute(() -> State.onTwitch(user, text));
                }
                if (socket == s) status = "Disconnected";
            } catch (IOException e) {
                status = "Disconnected, press Connect";
            }
        }, "donutmanager-twitch");
        t.setDaemon(true);
        t.start();
    }
}
