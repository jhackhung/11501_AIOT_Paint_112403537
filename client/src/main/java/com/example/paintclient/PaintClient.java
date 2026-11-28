package com.example.paintclient;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** 協作畫布 Client 核心 (純 Java)，協定見 PaintServer。callback 皆在背景執行緒。 */
public class PaintClient {

    public interface Listener {
        /** Server 分配了最終名稱與顏色，可以開始畫了 */
        void onYou(String name, int color);
        void onNote(String text);
        void onCanvasChanged();
        void onKicked();
        void onServerClosed();
        void onError(String message);
    }

    public final StrokeStore store = new StrokeStore();

    private final String host;
    private final int port;
    private final String name;
    private final Listener listener;
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private volatile Socket socket;
    private volatile PrintWriter out;
    private volatile boolean closedByUs = false;

    public PaintClient(String host, int port, String name, Listener listener) {
        this.host = host;
        this.port = port;
        this.name = name;
        this.listener = listener;
    }

    public void connect() {
        new Thread(() -> {
            boolean connected = false;
            boolean kicked = false;
            boolean bye = false;
            try {
                Socket s = new Socket();
                socket = s;
                s.connect(new InetSocketAddress(host, port), 5000);
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                PrintWriter w = new PrintWriter(new BufferedWriter(
                        new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8)), true);
                out = w;
                w.println("JOIN|" + name);
                connected = true;

                String line;
                while ((line = in.readLine()) != null) {
                    String[] p = line.split("\\|", -1);
                    try {
                        switch (p[0]) {
                            case "YOU":
                                listener.onYou(p[1], Integer.parseInt(p[2]));
                                break;
                            case "S": {
                                Stroke st = new Stroke(p[1], p[2], Integer.parseInt(p[3]));
                                Stroke.decodePoints(st, p[4]);
                                st.done = "1".equals(p[5]);
                                store.put(st);
                                listener.onCanvasChanged();
                                break;
                            }
                            case "B":
                                store.begin(p[1], p[2], Integer.parseInt(p[3]),
                                        Float.parseFloat(p[4]), Float.parseFloat(p[5]));
                                listener.onCanvasChanged();
                                break;
                            case "M":
                                store.move(p[1], Float.parseFloat(p[2]), Float.parseFloat(p[3]));
                                listener.onCanvasChanged();
                                break;
                            case "E":
                                store.end(p[1]);
                                break;
                            case "DEL":
                                store.remove(p[1]);
                                listener.onCanvasChanged();
                                break;
                            case "CLEARU":
                                store.removeByOwner(p[1]);
                                listener.onCanvasChanged();
                                break;
                            case "CLEAR":
                                store.clear();
                                listener.onCanvasChanged();
                                break;
                            case "NOTE":
                                listener.onNote(p[1]);
                                break;
                            case "KICK":
                                kicked = true;
                                break;
                            case "BYE":
                                bye = true;
                                break;
                            default:
                                break;
                        }
                    } catch (RuntimeException badMessage) {
                        // 忽略格式錯誤的訊息
                    }
                    if (kicked || bye) break;
                }
            } catch (IOException e) {
                if (!closedByUs && !connected) {
                    listener.onError(String.valueOf(e.getMessage()));
                    return;
                }
            } finally {
                closeSocket();
            }
            if (closedByUs || !connected) return;
            if (kicked) listener.onKicked();
            else listener.onServerClosed();   // 收到 BYE 或連線中斷
        }, "paint-reader").start();
    }

    // ---------------------------------------------------------------- 送出

    public void sendBegin(String id, float x, float y) {
        sendRaw("B|" + id + "|" + Stroke.fmt(x) + "|" + Stroke.fmt(y));
    }

    public void sendMove(String id, float x, float y) {
        sendRaw("M|" + id + "|" + Stroke.fmt(x) + "|" + Stroke.fmt(y));
    }

    public void sendEnd(String id) {
        sendRaw("E|" + id);
    }

    public void sendUndo() {
        sendRaw("UNDO|");
    }

    public void sendErase(String id) {
        sendRaw("ERASE|" + id);
    }

    public void sendClear() {
        sendRaw("CLEAR|");
    }

    private void sendRaw(String line) {
        try {
            sender.execute(() -> {
                PrintWriter w = out;
                if (w != null) w.println(line);
            });
        } catch (RejectedExecutionException ignored) { }
    }

    /** 正常離開 */
    public void leave() {
        if (closedByUs) return;
        closedByUs = true;
        try {
            sender.execute(() -> {
                PrintWriter w = out;
                if (w != null) w.println("LEAVE|");
                closeSocket();
            });
            sender.shutdown();
        } catch (RejectedExecutionException ignored) { }
    }

    private void closeSocket() {
        Socket s = socket;
        if (s != null) {
            try { s.close(); } catch (IOException ignored) { }
        }
    }
}
