package com.example.paintserver;

import java.util.ArrayList;
import java.util.List;

/** 一筆筆跡。座標使用「邏輯座標 0~1000」，不同螢幕大小的裝置畫面才會一致。 */
public class Stroke {
    public final String id;
    public final String owner;
    public final int color;               // ARGB
    public final List<float[]> pts = new ArrayList<>();   // 每個點 {x, y}
    public boolean done = false;          // 是否已經畫完 (手指抬起)

    public Stroke(String id, String owner, int color) {
        this.id = id;
        this.owner = owner;
        this.color = color;
    }

    /** 淺拷貝 (給畫面繪製使用，避免繪製時被網路執行緒修改) */
    Stroke copy() {
        Stroke s = new Stroke(id, owner, color);
        s.pts.addAll(pts);
        s.done = done;
        return s;
    }

    /** 序列化成 "x,y;x,y;..." */
    public String encodePoints() {
        StringBuilder sb = new StringBuilder();
        for (float[] p : pts) {
            if (sb.length() > 0) sb.append(';');
            sb.append(fmt(p[0])).append(',').append(fmt(p[1]));
        }
        return sb.toString();
    }

    public static void decodePoints(Stroke s, String text) {
        if (text == null || text.isEmpty()) return;
        for (String pair : text.split(";")) {
            String[] xy = pair.split(",");
            if (xy.length == 2) s.pts.add(new float[]{Float.parseFloat(xy[0]), Float.parseFloat(xy[1])});
        }
    }

    public static String fmt(float v) {
        return String.valueOf(Math.round(v * 10f) / 10f);
    }
}
