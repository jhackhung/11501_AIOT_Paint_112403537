package com.example.paintserver;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Enumeration;
import java.util.List;

/** 第二頁：畫布 + 使用者管理 (名稱 / IP / 顏色 / 清除 / 踢出) */
public class ServerPaintActivity extends AppCompatActivity {

    private PaintServer server;
    private PaintView paintView;
    private LinearLayout llUsers;
    private TextView tvUsers, tvNote;
    private final StringBuilder notes = new StringBuilder();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_server_paint);

        String name = getIntent().getStringExtra("SERVER_NAME");
        int port = getIntent().getIntExtra("PORT", 6100);

        TextView tvInfo = findViewById(R.id.tvInfo);
        tvNote = findViewById(R.id.tvNote);
        tvUsers = findViewById(R.id.tvUsers);
        llUsers = findViewById(R.id.llUsers);
        paintView = findViewById(R.id.paintView);
        Button btnClearAll = findViewById(R.id.btnClearAll);
        Button btnClose = findViewById(R.id.btnClose);

        tvInfo.setText(name + "  |  IP: " + getLocalIpAddress() + "  Port: " + port);

        server = new PaintServer(name, port, new PaintServer.Listener() {
            @Override
            public void onStarted(int p) {
                addNote("Server 已啟動 (port " + p + ")，等待使用者加入");
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    Toast.makeText(ServerPaintActivity.this, "Server 啟動失敗：" + message,
                            Toast.LENGTH_LONG).show();
                    finish();
                });
            }

            @Override
            public void onUsers(List<PaintServer.UserInfo> users) {
                runOnUiThread(() -> refreshUsers(users));
            }

            @Override
            public void onNote(String text) {
                addNote(text);
            }

            @Override
            public void onCanvasChanged() {
                paintView.postInvalidate();   // 可在任何執行緒呼叫
            }
        });
        paintView.setStore(server.store);
        paintView.setInteractive(false);       // Server 只顯示畫布
        server.start();

        btnClearAll.setOnClickListener(v -> server.clearAll());
        btnClose.setOnClickListener(v -> finish());   // finish -> onDestroy -> server.stop()
    }

    private void addNote(String text) {
        runOnUiThread(() -> {
            notes.append(text).append('\n');
            // 只顯示最後兩行
            String[] lines = notes.toString().split("\n");
            int from = Math.max(0, lines.length - 2);
            StringBuilder sb = new StringBuilder();
            for (int i = from; i < lines.length; i++) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(lines[i]);
            }
            tvNote.setText(sb.toString());
        });
    }

    private void refreshUsers(List<PaintServer.UserInfo> users) {
        tvUsers.setText("使用者 (" + users.size() + ")");
        llUsers.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (PaintServer.UserInfo u : users) {
            View row = inflater.inflate(R.layout.item_user, llUsers, false);
            row.findViewById(R.id.vColor).setBackgroundColor(u.color);
            ((TextView) row.findViewById(R.id.tvUser)).setText(u.name + "\n" + u.ip);
            row.findViewById(R.id.btnClearUser).setOnClickListener(v -> server.clearUser(u.name));
            row.findViewById(R.id.btnKick).setOnClickListener(v -> server.kick(u.name));
            llUsers.addView(row);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (server != null) server.stop();   // 通知所有 Client 安全斷線
    }

    public static String getLocalIpAddress() {
        try {
            for (Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
                 en.hasMoreElements(); ) {
                NetworkInterface intf = en.nextElement();
                for (Enumeration<InetAddress> addrs = intf.getInetAddresses(); addrs.hasMoreElements(); ) {
                    InetAddress a = addrs.nextElement();
                    if (!a.isLoopbackAddress() && !a.isLinkLocalAddress() && a instanceof Inet4Address) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (SocketException ex) {
            Log.e("IpAddress", ex.toString());
        }
        return "unknown";
    }
}
