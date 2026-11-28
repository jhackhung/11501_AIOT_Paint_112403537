package com.example.paintclient;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;

/**
 * 畫布。內容全部來自 StrokeStore。
 * 畫布固定是「置中的正方形」，邏輯座標 0~1000，所以不同尺寸的手機 / 模擬器看到的畫面一致。
 * - Server 端：interactive = false，只顯示
 * - Client 端：interactive = true，可畫畫 / 橡皮擦 (整筆刪除)
 */
public class PaintView extends View {

    public interface Callback {
        void onBegin(String id, float x, float y);
        void onMove(String id, float x, float y);
        void onEnd(String id);
        void onErase(String id);
    }

    public static final int MODE_DRAW = 0;
    public static final int MODE_ERASE = 1;

    private StrokeStore store;
    private Callback callback;
    private boolean interactive = false;
    private int mode = MODE_DRAW;
    private String myName;
    private int myColor = 0xFF000000;
    private int counter = 0;
    private String currentId;

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boardPaint = new Paint();
    private final Paint borderPaint = new Paint();
    private final Path path = new Path();
    private float side, ox, oy;

    public PaintView(Context context) {
        this(context, null);
    }

    public PaintView(Context context, AttributeSet attrs) {
        super(context, attrs);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        dotPaint.setStyle(Paint.Style.FILL);
        boardPaint.setColor(0xFFFFFFFF);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setColor(0xFF757575);
        borderPaint.setStrokeWidth(3f);
    }

    public void setStore(StrokeStore store) {
        this.store = store;
        postInvalidate();
    }

    public void setCallback(Callback callback) {
        this.callback = callback;
    }

    public void setInteractive(boolean interactive) {
        this.interactive = interactive;
    }

    public void setMode(int mode) {
        this.mode = mode;
    }

    public void setIdentity(String name, int color) {
        this.myName = name;
        this.myColor = color;
    }

    // ---------------------------------------------------------------- 繪製

    private void computeGeometry() {
        side = Math.min(getWidth(), getHeight());
        ox = (getWidth() - side) / 2f;
        oy = (getHeight() - side) / 2f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        computeGeometry();
        canvas.drawColor(0xFFBDBDBD);
        canvas.drawRect(ox, oy, ox + side, oy + side, boardPaint);
        if (store != null) {
            canvas.save();
            canvas.clipRect(ox, oy, ox + side, oy + side);
            float w = Math.max(4f, side * 0.01f);
            linePaint.setStrokeWidth(w);
            List<Stroke> strokes = store.copy();
            for (Stroke s : strokes) drawStroke(canvas, s, w);
            canvas.restore();
        }
        canvas.drawRect(ox, oy, ox + side, oy + side, borderPaint);
    }

    private void drawStroke(Canvas canvas, Stroke s, float w) {
        int n = s.pts.size();
        if (n == 0) return;
        if (n == 1) {
            dotPaint.setColor(s.color);
            float[] p = s.pts.get(0);
            canvas.drawCircle(ox + p[0] / 1000f * side, oy + p[1] / 1000f * side, w / 2f, dotPaint);
            return;
        }
        linePaint.setColor(s.color);
        path.reset();
        float[] first = s.pts.get(0);
        path.moveTo(ox + first[0] / 1000f * side, oy + first[1] / 1000f * side);
        for (int i = 1; i < n; i++) {
            float[] p = s.pts.get(i);
            path.lineTo(ox + p[0] / 1000f * side, oy + p[1] / 1000f * side);
        }
        canvas.drawPath(path, linePaint);
    }

    // ---------------------------------------------------------------- 觸控

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!interactive || store == null || myName == null) return false;
        computeGeometry();
        if (side <= 0) return false;
        float lx = clamp((e.getX() - ox) / side * 1000f);
        float ly = clamp((e.getY() - oy) / side * 1000f);

        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                if (mode == MODE_DRAW) {
                    currentId = myName + "-" + (++counter);
                    store.begin(currentId, myName, myColor, lx, ly);
                    if (callback != null) callback.onBegin(currentId, lx, ly);
                    invalidate();
                } else {
                    erase(lx, ly);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mode == MODE_DRAW && currentId != null) {
                    store.move(currentId, lx, ly);
                    if (callback != null) callback.onMove(currentId, lx, ly);
                    invalidate();
                } else if (mode == MODE_ERASE) {
                    erase(lx, ly);
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mode == MODE_DRAW && currentId != null) {
                    store.end(currentId);
                    if (callback != null) callback.onEnd(currentId);
                    currentId = null;
                    invalidate();
                }
                return true;
            default:
                return true;
        }
    }

    /** 橡皮擦：只會刪除「自己的」筆跡，而且是整筆刪除 */
    private void erase(float lx, float ly) {
        String id = store.findHit(myName, lx, ly, 30f);
        if (id != null) {
            store.remove(id);
            if (callback != null) callback.onErase(id);
            invalidate();
        }
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1000f, v));
    }
}
