package com.example.paintserver;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 所有筆跡的集合。所有方法都 synchronized，網路執行緒與 UI 執行緒可同時使用。 */
public class StrokeStore {
    private final LinkedHashMap<String, Stroke> map = new LinkedHashMap<>();

    public synchronized boolean begin(String id, String owner, int color, float x, float y) {
        if (map.containsKey(id)) return false;
        Stroke s = new Stroke(id, owner, color);
        s.pts.add(new float[]{x, y});
        map.put(id, s);
        return true;
    }

    public synchronized void move(String id, float x, float y) {
        Stroke s = map.get(id);
        if (s != null && !s.done) s.pts.add(new float[]{x, y});
    }

    public synchronized void end(String id) {
        Stroke s = map.get(id);
        if (s != null) s.done = true;
    }

    /** 放入完整的一筆 (新使用者加入時同步用) */
    public synchronized void put(Stroke s) {
        map.put(s.id, s);
    }

    public synchronized String ownerOf(String id) {
        Stroke s = map.get(id);
        return s == null ? null : s.owner;
    }

    public synchronized boolean remove(String id) {
        return map.remove(id) != null;
    }

    /** 移除某使用者所有筆跡，回傳被移除的數量 */
    public synchronized int removeByOwner(String owner) {
        int n = 0;
        for (java.util.Iterator<Map.Entry<String, Stroke>> it = map.entrySet().iterator(); it.hasNext(); ) {
            if (it.next().getValue().owner.equals(owner)) {
                it.remove();
                n++;
            }
        }
        return n;
    }

    public synchronized void clear() {
        map.clear();
    }

    /** 某使用者「最後一筆」的 id (撤銷用)，沒有則回傳 null */
    public synchronized String lastIdOf(String owner) {
        String last = null;
        for (Stroke s : map.values()) if (s.owner.equals(owner)) last = s.id;
        return last;
    }

    public synchronized List<Stroke> copy() {
        List<Stroke> list = new ArrayList<>(map.size());
        for (Stroke s : map.values()) list.add(s.copy());
        return list;
    }

    /** 橡皮擦：找出 owner 的筆跡中，離 (x,y) 在 radius 以內、最上層 (最後畫) 的一筆 */
    public synchronized String findHit(String owner, float x, float y, float radius) {
        String hit = null;
        for (Stroke s : map.values()) {
            if (!s.owner.equals(owner)) continue;
            if (distanceToStroke(s, x, y) <= radius) hit = s.id;   // 後面的覆蓋前面的 → 取最後一筆
        }
        return hit;
    }

    private static float distanceToStroke(Stroke s, float x, float y) {
        float best = Float.MAX_VALUE;
        int n = s.pts.size();
        if (n == 1) {
            float[] p = s.pts.get(0);
            return (float) Math.hypot(x - p[0], y - p[1]);
        }
        for (int i = 0; i + 1 < n; i++) {
            float[] a = s.pts.get(i), b = s.pts.get(i + 1);
            best = Math.min(best, distToSegment(x, y, a[0], a[1], b[0], b[1]));
        }
        return best;
    }

    private static float distToSegment(float px, float py, float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay;
        float len2 = dx * dx + dy * dy;
        float t = len2 == 0 ? 0 : ((px - ax) * dx + (py - ay) * dy) / len2;
        t = Math.max(0, Math.min(1, t));
        return (float) Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }
}
