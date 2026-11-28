package com.example.paintserver;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * 協作畫布 Server 核心 (純 Java)。Server 持有「權威」的筆跡資料 (store)，
 * 負責轉發給所有 Client、新使用者加入時同步目前畫面。callback 皆在背景執行緒。
 *
 * 協定 (一行一則，| 分隔，座標是 0~1000 的邏輯座標)
 *  Client -> Server
 *    JOIN|名稱
 *    B|筆跡id|x|y        開始一筆        M|筆跡id|x|y   移動        E|筆跡id   結束
 *    UNDO|                撤銷自己最後一筆
 *    ERASE|筆跡id         橡皮擦：刪除自己的一整筆
 *    CLEAR|               清除自己所有筆跡
 *    LEAVE|
 *  Server -> Client
 *    YOU|名稱|顏色        (被分配的名稱與顏色)
 *    S|id|owner|color|x,y;x,y|done   完整同步一筆 (新加入者收到現有畫面)
 *    B|id|owner|color|x|y   M|id|x|y   E|id           (其他人的即時筆跡)
 *    DEL|id    CLEARU|owner    CLEAR|                   (刪除)
 *    NOTE|通知文字         KICK|        BYE|
 */
public class PaintServer {

    public static class UserInfo {
        public final String name;
        public final String ip;
        public final int color;

        UserInfo(String name, String ip, int color) {
            this.name = name;
            this.ip = ip;
            this.color = color;
        }
    }

    public interface Listener {
        void onStarted(int port);
        void onError(String message);
        void onUsers(List<UserInfo> users);
        void onNote(String text);
        /** 畫布內容有變動 → 請重畫 */
        void onCanvasChanged();
    }

    /** 分配給使用者的顏色 (ARGB) */
    static final int[] PALETTE = {
            0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFFFB8C00, 0xFF8E24AA,
            0xFF00ACC1, 0xFFD81B60, 0xFF6D4C41, 0xFF7CB342, 0xFF3949AB
    };

    public final StrokeStore store = new StrokeStore();

    private final String serverName;
    private final int port;
    private final Listener listener;
    private final List<Handler> handlers = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();    // 「改資料 + 轉發」必須是同一個原子動作，新加入者才不會漏資料
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private volatile boolean running = false;
    private volatile ServerSocket serverSocket;
    private int colorCounter = 0;

    public PaintServer(String serverName, int port, Listener listener) {
        this.serverName = clean(serverName);
        this.port = port;
        this.listener = listener;
    }

    public String getServerName() {
        return serverName;
    }

    public void start() {
        running = true;
        new Thread(() -> {
            try {
                ServerSocket ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress(port));
                serverSocket = ss;
                listener.onStarted(port);
                notifyUsers();
                while (running) {
                    Socket s = ss.accept();
                    new Thread(new Handler(s), "paint-handler").start();
                }
            } catch (IOException e) {
                if (running) listener.onError(String.valueOf(e.getMessage()));
            }
        }, "paint-accept").start();
    }

    // ---------------------------------------------------------------- Server 端管理功能

    /** 清除整個畫布 */
    public void clearAll() {
        synchronized (lock) {
            store.clear();
            sendAll("CLEAR|");
        }
        listener.onCanvasChanged();
        note("Server 清除了整個畫布");
    }

    /** 清除指定使用者的所有筆跡 */
    public void clearUser(String name) {
        synchronized (lock) {
            store.removeByOwner(name);
            sendAll("CLEARU|" + name);
        }
        listener.onCanvasChanged();
        note("Server 清除了 " + name + " 的筆跡");
    }

    /** 踢出使用者 (筆跡會在他的連線結束時一併清除) */
    public void kick(String name) {
        for (Handler h : handlers) {
            if (name.equals(h.name)) {
                h.kicked = true;
                h.send("KICK|");
                try {
                    sender.execute(h::closeQuietly);   // 排在 KICK| 後面，確保對方先收到通知
                } catch (RejectedExecutionException ignored) { }
                return;
            }
        }
    }

    /** 關閉 Server：通知所有人安全斷線 */
    public void stop() {
        if (!running) return;
        running = false;
        sendAll("BYE|");
        try {
            sender.execute(() -> {
                for (Handler h : handlers) h.closeQuietly();
                ServerSocket ss = serverSocket;
                if (ss != null) {
                    try { ss.close(); } catch (IOException ignored) { }
                }
            });
            sender.shutdown();
        } catch (RejectedExecutionException ignored) { }
    }

    // ---------------------------------------------------------------- 內部工具

    private void sendAll(String line) {
        for (Handler h : handlers) h.send(line);
    }

    private void relay(String line, Handler except) {
        for (Handler h : handlers) if (h != except) h.send(line);
    }

    private void note(String text) {
        sendAll("NOTE|" + text);
        listener.onNote(text);
    }

    private void notifyUsers() {
        List<UserInfo> list = new ArrayList<>();
        for (Handler h : handlers) list.add(new UserInfo(h.name, h.ip, h.color));
        listener.onUsers(list);
    }

    /** 挑一個目前沒人使用的顏色 (10 色用完才會重複) */
    private int pickColor() {
        for (int c : PALETTE) {
            boolean used = false;
            for (Handler h : handlers) if (h.color == c) used = true;
            if (!used) return c;
        }
        return PALETTE[(colorCounter++) % PALETTE.length];
    }

    private String uniqueName(String wanted) {
        String n = wanted;
        int i = 2;
        while (nameExists(n)) n = wanted + "_" + (i++);
        return n;
    }

    private boolean nameExists(String n) {
        if (n.equalsIgnoreCase(serverName)) return true;
        for (Handler h : handlers) if (n.equalsIgnoreCase(h.name)) return true;
        return false;
    }

    static String clean(String s) {
        if (s == null) s = "";
        s = s.replace("|", "_").replace(",", "_").replace(";", "_")
                .replace("\n", " ").replace("\r", " ").trim();
        return s.isEmpty() ? "Anonymous" : s;
    }

    // ---------------------------------------------------------------- 每個 Client 一個 Handler

    private class Handler implements Runnable {
        final Socket socket;
        volatile String name;
        volatile int color;
        volatile boolean kicked = false;
        volatile PrintWriter out;
        String ip;

        Handler(Socket s) {
            this.socket = s;
        }

        void send(String line) {
            try {
                sender.execute(() -> {
                    PrintWriter w = out;
                    if (w != null) w.println(line);
                });
            } catch (RejectedExecutionException ignored) { }
        }

        void closeQuietly() {
            try { socket.close(); } catch (IOException ignored) { }
        }

        @Override
        public void run() {
            boolean joined = false;
            try {
                ip = socket.getInetAddress().getHostAddress();
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                out = new PrintWriter(new BufferedWriter(
                        new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)), true);

                String first = in.readLine();
                if (first == null || !first.startsWith("JOIN|")) return;

                synchronized (lock) {
                    name = uniqueName(clean(first.substring(5)));
                    color = pickColor();
                    handlers.add(this);
                    joined = true;
                    send("YOU|" + name + "|" + color);
                    for (Stroke s : store.copy()) {          // 把目前畫面同步給新加入者
                        send("S|" + s.id + "|" + s.owner + "|" + s.color + "|"
                                + s.encodePoints() + "|" + (s.done ? 1 : 0));
                    }
                }
                note(name + " 加入了畫布");
                notifyUsers();

                String line;
                while ((line = in.readLine()) != null) {
                    if (line.startsWith("LEAVE")) break;
                    try {
                        handle(line.split("\\|", -1));
                    } catch (RuntimeException badMessage) {
                        // 格式錯誤的訊息直接忽略，不讓 Server 當掉
                    }
                }
            } catch (IOException ignored) {
                // 連線中斷 (異常關閉 App、被踢、Server 關閉) 都會走到這
            } finally {
                closeQuietly();
                if (joined) {
                    synchronized (lock) {
                        handlers.remove(this);
                        store.removeByOwner(name);            // 離開 / 被踢出 → 清除他所有筆跡
                        if (running) sendAll("CLEARU|" + name);
                    }
                    listener.onCanvasChanged();
                    if (running) {
                        note(name + (kicked ? " 被踢出了畫布" : " 離開了畫布"));
                        notifyUsers();
                    }
                }
            }
        }

        private void handle(String[] p) {
            switch (p[0]) {
                case "B": {
                    float x = clamp(Float.parseFloat(p[2])), y = clamp(Float.parseFloat(p[3]));
                    synchronized (lock) {
                        if (store.begin(p[1], name, color, x, y)) {
                            relay("B|" + p[1] + "|" + name + "|" + color + "|" + Stroke.fmt(x) + "|" + Stroke.fmt(y), this);
                        }
                    }
                    listener.onCanvasChanged();
                    break;
                }
                case "M": {
                    float x = clamp(Float.parseFloat(p[2])), y = clamp(Float.parseFloat(p[3]));
                    synchronized (lock) {
                        if (name.equals(store.ownerOf(p[1]))) {
                            store.move(p[1], x, y);
                            relay("M|" + p[1] + "|" + Stroke.fmt(x) + "|" + Stroke.fmt(y), this);
                        }
                    }
                    listener.onCanvasChanged();
                    break;
                }
                case "E":
                    synchronized (lock) {
                        if (name.equals(store.ownerOf(p[1]))) {
                            store.end(p[1]);
                            relay("E|" + p[1], this);
                        }
                    }
                    break;
                case "UNDO":
                    synchronized (lock) {
                        String id = store.lastIdOf(name);
                        if (id != null) {
                            store.remove(id);
                            sendAll("DEL|" + id);
                        }
                    }
                    listener.onCanvasChanged();
                    break;
                case "ERASE":
                    synchronized (lock) {
                        if (name.equals(store.ownerOf(p[1]))) {   // 只能刪自己的筆跡
                            store.remove(p[1]);
                            sendAll("DEL|" + p[1]);
                        }
                    }
                    listener.onCanvasChanged();
                    break;
                case "CLEAR":
                    synchronized (lock) {
                        store.removeByOwner(name);
                        sendAll("CLEARU|" + name);
                    }
                    listener.onCanvasChanged();
                    break;
                default:
                    break;
            }
        }
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1000f, v));
    }
}
