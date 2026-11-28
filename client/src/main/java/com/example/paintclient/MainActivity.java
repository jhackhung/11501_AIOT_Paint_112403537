package com.example.paintclient;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/** 第一頁：輸入名稱、Server IP、Port */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        EditText etName = findViewById(R.id.etName);
        EditText etIp = findViewById(R.id.etIp);
        EditText etPort = findViewById(R.id.etPort);
        Button btnConnect = findViewById(R.id.btnConnect);

        btnConnect.setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            String ip = etIp.getText().toString().trim();
            int port;
            try {
                port = Integer.parseInt(etPort.getText().toString().trim());
            } catch (NumberFormatException e) {
                port = -1;
            }
            if (name.isEmpty() || ip.isEmpty() || port < 1024 || port > 65535) {
                Toast.makeText(this, "請輸入名稱、IP，Port 需介於 1024~65535", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent it = new Intent(this, ClientPaintActivity.class);
            it.putExtra("NAME", name);
            it.putExtra("IP", ip);
            it.putExtra("PORT", port);
            startActivity(it);
        });
    }
}
