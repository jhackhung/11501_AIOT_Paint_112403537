package com.example.paintserver;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/** 第一頁：輸入 Server 名稱 (可順便設定 Port) */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        EditText etName = findViewById(R.id.etServerName);
        EditText etPort = findViewById(R.id.etPort);
        Button btnStart = findViewById(R.id.btnStart);

        btnStart.setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(this, "請輸入 Server 名稱", Toast.LENGTH_SHORT).show();
                return;
            }
            int port;
            try {
                port = Integer.parseInt(etPort.getText().toString().trim());
            } catch (NumberFormatException e) {
                port = -1;
            }
            if (port < 1024 || port > 65535) {
                Toast.makeText(this, "Port 必須介於 1024~65535", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent it = new Intent(this, ServerPaintActivity.class);
            it.putExtra("SERVER_NAME", name);   // Extras：key-value
            it.putExtra("PORT", port);
            startActivity(it);
        });
    }
}
