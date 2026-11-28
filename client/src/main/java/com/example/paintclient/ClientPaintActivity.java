package com.example.paintclient;

import android.os.Bundle;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/** 第二頁：畫布 + 工具列 + 通知欄 */
public class ClientPaintActivity extends AppCompatActivity {

    private PaintClient client;
    private PaintView paintView;
    private TextView tvInfo, tvNote;
    private ScrollView scrollNote;
    private Button btnPen, btnEraser;
    private volatile String myName;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_client_paint);

        String name = getIntent().getStringExtra("NAME");
        String ip = getIntent().getStringExtra("IP");
        int port = getIntent().getIntExtra("PORT", 6100);

        tvInfo = findViewById(R.id.tvInfo);
        tvNote = findViewById(R.id.tvNote);
        scrollNote = findViewById(R.id.scrollNote);
        paintView = findViewById(R.id.paintView);
        btnPen = findViewById(R.id.btnPen);
        btnEraser = findViewById(R.id.btnEraser);
        Button btnUndo = findViewById(R.id.btnUndo);
        Button btnClear = findViewById(R.id.btnClear);
        Button btnLeave = findViewById(R.id.btnLeave);

        tvInfo.setText(name + " → " + ip + ":" + port + " (連線中…)");

        client = new PaintClient(ip, port, name, new PaintClient.Listener() {
            @Override
            public void onYou(String finalName, int color) {
                myName = finalName;
                runOnUiThread(() -> {
                    tvInfo.setText(finalName + " → " + ip + ":" + port);
                    tvInfo.setTextColor(color);                 // 資訊列用自己的筆跡顏色顯示
                    paintView.setIdentity(finalName, color);    // 之後才能開始畫
                });
            }

            @Override
            public void onNote(String text) {
                addNote(text);
            }

            @Override
            public void onCanvasChanged() {
                paintView.postInvalidate();
            }

            @Override
            public void onKicked() {
                runOnUiThread(() -> {
                    Toast.makeText(ClientPaintActivity.this, "你已被 Server 踢出", Toast.LENGTH_LONG).show();
                    finish();   // 回到連線畫面
                });
            }

            @Override
            public void onServerClosed() {
                runOnUiThread(() -> {
                    Toast.makeText(ClientPaintActivity.this, "Server 已關閉，連線結束",
                            Toast.LENGTH_LONG).show();
                    finish();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    Toast.makeText(ClientPaintActivity.this, "連線失敗：" + message,
                            Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        });

        paintView.setStore(client.store);
        paintView.setInteractive(true);
        paintView.setCallback(new PaintView.Callback() {
            @Override
            public void onBegin(String id, float x, float y) {
                client.sendBegin(id, x, y);
            }

            @Override
            public void onMove(String id, float x, float y) {
                client.sendMove(id, x, y);
            }

            @Override
            public void onEnd(String id) {
                client.sendEnd(id);
            }

            @Override
            public void onErase(String id) {
                client.sendErase(id);
            }
        });
        client.connect();

        btnPen.setOnClickListener(v -> setMode(PaintView.MODE_DRAW));
        btnEraser.setOnClickListener(v -> setMode(PaintView.MODE_ERASE));
        setMode(PaintView.MODE_DRAW);

        // 撤銷：移除自己最後一筆 (本機立即生效，Server 也會同步刪除並通知所有人)
        btnUndo.setOnClickListener(v -> {
            if (myName == null) return;
            String id = client.store.lastIdOf(myName);
            if (id != null) client.store.remove(id);
            paintView.invalidate();
            client.sendUndo();
        });

        // 清除：只清除自己的所有筆跡
        btnClear.setOnClickListener(v -> {
            if (myName == null) return;
            client.store.removeByOwner(myName);
            paintView.invalidate();
            client.sendClear();
        });

        btnLeave.setOnClickListener(v -> finish());   // finish -> onDestroy -> leave()
    }

    private void setMode(int mode) {
        paintView.setMode(mode);
        btnPen.setAlpha(mode == PaintView.MODE_DRAW ? 1f : 0.45f);
        btnEraser.setAlpha(mode == PaintView.MODE_ERASE ? 1f : 0.45f);
    }

    private void addNote(String text) {
        runOnUiThread(() -> {
            tvNote.append(text + "\n");
            scrollNote.post(() -> scrollNote.fullScroll(ScrollView.FOCUS_DOWN));
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (client != null) client.leave();
    }
}
