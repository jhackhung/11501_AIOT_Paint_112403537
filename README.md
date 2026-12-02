# socket_bonus — Android 多人協作畫布

以 **純 Java Socket (TCP)** 實作的即時協作畫板。一台手機當 **Server**（持有權威畫布資料並管理使用者），其他手機以 **Client** 連線，所有人的筆跡會即時同步呈現。是 Socket 聊天室的延伸（Bonus）。

## 功能

**Client**
- 即時繪圖，每位使用者由 Server 分配專屬顏色（10 色，用完才重複）
- 畫筆 / 橡皮擦模式（橡皮擦以整筆為單位，只能刪除自己的筆跡）
- 撤銷（Undo）自己最後一筆、清除自己所有筆跡
- 新加入時自動同步目前完整畫面
- 被踢出、Server 關閉時皆有明確提示

**Server**
- 同步顯示畫布，列出所有使用者的名稱、IP 與顏色
- 清除整個畫布、清除指定使用者筆跡、踢出使用者
- 使用者離開或被踢出時，其筆跡一併清除
- 加入 / 離開 / 管理操作會以通知廣播給所有人

## 專案結構

```
socket_bonus/
├── server/   # Server App  (com.example.paintserver)
│   ├── PaintServer.java         # Server 核心：連線、協定處理、轉發、管理功能
│   ├── StrokeStore.java         # 筆跡集合（執行緒安全、橡皮擦命中判定）
│   ├── Stroke.java              # 單一筆跡與序列化
│   ├── PaintView.java           # 畫布 View
│   ├── MainActivity.java        # 輸入名稱與 Port
│   └── ServerPaintActivity.java # 畫布 + 使用者管理
├── client/   # Client App  (com.example.paintclient)
│   ├── PaintClient.java         # Client 核心：連線、收發筆跡事件
│   ├── StrokeStore / Stroke / PaintView
│   ├── MainActivity.java        # 輸入名稱、Server IP、Port
│   └── ClientPaintActivity.java # 繪圖畫面與工具列
└── gradle/libs.versions.toml
```

## 環境需求

| 項目 | 版本 |
| --- | --- |
| Android Gradle Plugin | 8.5.1 |
| compileSdk / targetSdk | 34 |
| minSdk | 25（Android 7.1） |
| Java | 1.8 |

## 建置與執行

```bash
./gradlew :server:assembleDebug :client:assembleDebug
```

或用 Android Studio 開啟後，分別把 `server`、`client` 模組安裝到不同裝置。APK 位於各模組 `build/outputs/apk/debug/`。

## 使用方式

1. 兩端裝置連到同一個區域網路。
2. **Server**：開啟 *Paint Server*，輸入名稱與 Port（預設 `6100`，範圍 1024–65535）；畫面頂端會顯示本機 IP 與 Port。
3. **Client**：輸入名稱、Server IP 與 Port 後連線，即可開始作畫。
4. Server 可從使用者列表清除某人筆跡或踢出，亦可一鍵清除全部。

## 通訊協定

純文字、**一行一則**、以 `|` 分隔、UTF-8。座標為 **0–1000 的邏輯座標**，讓不同螢幕尺寸的裝置畫面一致。

**Client → Server**

| 訊息 | 說明 |
| --- | --- |
| `JOIN\|名稱` | 加入（首行必須） |
| `B\|id\|x\|y` | 開始一筆 |
| `M\|id\|x\|y` | 筆跡移動 |
| `E\|id` | 結束一筆 |
| `UNDO\|` | 撤銷自己最後一筆 |
| `ERASE\|id` | 刪除自己的整筆 |
| `CLEAR\|` | 清除自己所有筆跡 |
| `LEAVE\|` | 正常離開 |

**Server → Client**

| 訊息 | 說明 |
| --- | --- |
| `YOU\|名稱\|顏色` | 分配的最終名稱與 ARGB 顏色 |
| `S\|id\|owner\|color\|x,y;x,y\|done` | 完整同步一筆（供新加入者） |
| `B\|id\|owner\|color\|x\|y`、`M\|id\|x\|y`、`E\|id` | 其他人的即時筆跡 |
| `DEL\|id`、`CLEARU\|owner`、`CLEAR\|` | 刪除單筆 / 某使用者 / 全部 |
| `NOTE\|文字` | 通知訊息 |
| `KICK\|`、`BYE\|` | 被踢出 / Server 關閉 |

## 設計重點

- **Server 為權威**：所有筆跡存在 Server 的 `StrokeStore`，Client 端各自維護鏡像副本。
- **原子性**：「修改資料 + 轉發」包在同一個 `lock` 內，確保新加入者的快照同步（`S|`）不會漏掉或重複筆跡。
- **權限檢查**：`M`、`E`、`ERASE` 皆驗證筆跡 owner，使用者只能操作自己的筆跡。
- **輸入防護**：座標會被限制在 0–1000；格式錯誤的訊息被忽略，不會使 Server 當掉。
- **單一送出執行緒**：所有寫入走單執行緒 `ExecutorService`，避免多執行緒同時寫同一個 socket，並保證 `KICK|` 先於連線關閉送達。
- **背景 Callback**：`Listener` 於背景執行緒呼叫，UI 需使用 `runOnUiThread`。
- **繪製安全**：`StrokeStore.copy()` 提供快照，避免繪圖時被網路執行緒修改。

## 已知限制

- 明文傳輸，無加密與驗證，僅適用於信任的區域網路。
- 畫布不持久化，Server 關閉後內容即消失。
- 橡皮擦以整筆刪除，不支援局部擦除；Undo 只對自己的筆跡有效。
