# WahOnAr-Metropolis 20.3.0 完整更新內容與版本紀錄

> **適用環境**：Minecraft 1.19.4 (Fabric) ｜ Java 17 ｜ Fabric Loader 0.18.4 ｜ Fabric API 0.87.2+1.19.4  
> **相容核心**：EMTR 3.3.1（Build 41 / Build 42）＋ ENTE 1.4.30（同時向下相容原版 MTR 3）  
> **最新交付版本**：`WahOnAr-Metropolis 20.3.0`（v10）  
> 本文件由合併版《WahOnAr-Metropolis 20.3.0 & WahOnAr-Border 1.1.0 完整更新內容與版本紀錄》拆分出的 Metropolis 部分；Border 部分見 `wahonar_border_1_1_0_changelog.md`。

---

## 一、模組定位與單向依賴架構

| 模組 | 版本（最新修訂） | 定位與依賴關係 |
| :--- | :--- | :--- |
| **WahOnAr-Metropolis** | `20.3.0`（v10） | 純通用鐵路、本地飛機／渡輪／纜車售票機、0.7.3 半高月台門與基礎票務；**零依賴 WahOnAr-Border**，可完全獨立運行。 |
| **WahOnAr-Border** | `1.1.0`（v20） | 國際與口岸 DLC 擴充模組，於 `fabric.mod.json` **單向宣告依賴 `metropolis >= 20.3.0`**；複用本體 EV23 售票機 UI、閘機模型與彈出／回收動畫，並透過 `BorderApiRegistry` 註冊跨區與票務掛鉤。 |

---

## 二、WahOnAr-Metropolis 20.3.0（本體模組）完整更新內容

### 1. 可選擴充掛鉤介面（`BorderApiRegistry`）
- 未安裝 `WahOnAr-Border` 時所有掛鉤皆不啟用，普通售票機、閘機與補票機維持原版行為，貨幣符號預設為 `$`。
- 載入 `WahOnAr-Border` 後才啟用以下掛鉤：
  - `RegionResolver`：查詢座標所屬地區、母國與貨幣符號。
  - `InternationalTicketFilter`：確保原版 MTR／EMTR 閘機與 Metropolis 普通／IC／轉車閘機永不接受國際票種，持國際票拍卡一律攔截並提示改走國際線閘機。
  - `TurnstileTapHook`：支援 DLC 介入閘機拍卡流程。
  - `checkedIntlTicketChecker`：防止已檢票國際旅程票被誤認或繞過。
  - `hiddenVendorRouteChecker` / `hiddenVendorStationChecker`：依 DLC 各區／各站權限設定，於本地售票機自動隱藏指定路線或車站。
  - **純國內自動隔離**：普通售票機自動過濾非本地（不同母國）車站、純外國路線與目前所在車站。

### 2. 多元交通售票機
- **本地飛機＋渡輪售票機**：依 EMTR `TransportMode.AIRPLANE` 與 `BOAT` 篩選本地航線與渡輪路線，單一票價（不設艙等／票等），沿用 `mtr_balance` 與背包滿防吃票保護（`info.metropolis.inventory_full`）。
- **纜車售票機**：依 `TransportMode.CABLE_CAR` 篩選路線，支援「單程票」、「來回票（`remaining_rides = 2`，去程不回收、回程才回收）」與「觀光一日券（當日無限次搭乘、隔日自動失效）」。

### 3. 票務、補票與 IC 卡整合
- **舊版 IC 卡餘額繼承**：首次使用 20.2.1 以前帶獨立 NBT `balance` 的舊版 IC 卡時，自動轉存至玩家 `mtr_balance` 並清零防重複領取。
- **補票機防漏洞與計價優化**：
  - 補票畫面（`FareAdjPaymentScreen` / `FareAdjScreenNoTicket`）與 `MtrFareUtil` 強化實際扣款驗證與餘額同步。
  - 啟用 DLC 時，持一般車票跨母國企圖於普通補票機補票出站將直接阻擋，提示改洽口岸服務中心。
- **售票機與充值介面同步**：統一 `TicketVendorScreen2`、`TicketVendorScreenBuyIC`、`CardChargeScreen` 與伺服器端 `MetroServerNetwork` / `MetroClientNetwork` 的同步流程，消除扣款／餘額顯示落差。

### 4. 閘機外觀、常開式設定與創造模式分區
- **六款閘機獨立分色（全系列不撞色）**：本體維持普通閘機（藍）、IC 卡專用閘機（粉紫）、轉車閘機（黃），與 DLC 三款完全區隔。
- **常開式綠箭頭閘機**：支援常開模式僅顯示綠箭頭指引，兼顧通行視覺與防逃票判定。
- **創造模式物品欄分區**：依「普通／IC／轉車閘機區」、「各類售票機與補票機區」、「0.7.3 站場建築方塊區」整齊排列。

### 5. 即時班次與細節優化
- 整合 `EmtrApi.server(level)` 讀取月台／登機口／泊位名稱與下一班倒數（原版 MTR 3 環境自動安全隱藏）。
- 安檢門維持單一 `dangerItems` 管制清單（不分級），觸發警報時明確顯示違禁品名稱。

---

## 三、版本迭代紀錄（Changelog）—— WahOnAr-Metropolis（`20.2.1` → `20.3.0-v10`）
- **20.2.1**：修正雲端倉庫視窗高度超出 240px 覆蓋快捷欄問題、整合 Manage 面板並建立視窗版面自檢測試（詳見原 `CHANGELOG.md`）。
- **20.2.2 ～ 20.2.5**：EMTR 3.3.1 適配補強、閘機與售票機貼圖／防吃票修正、架構重構準備拆離邊境模組。
- **20.3.0（初始整合 ～ v06）**：正式與 `WahOnAr-Border` 徹底解耦為零依賴本體；新增 `BorderApiRegistry` 可選掛鉤、本地飛機／渡輪／纜車售票機、舊版 IC 卡餘額繼承、`EmtrApi` 即時班次與六色閘機分區。
- **20.3.0 v07 ～ v08**：修正補票機無票畫面（`FareAdjScreenNoTicket`）與跨國補票防繞過、`BlockTurnstile` 常開綠箭頭與 `TurnstileTapHook` 聯動。
- **20.3.0 v09**：新增 `hiddenVendorRouteChecker` / `hiddenVendorStationChecker` 與 `checkedIntlTicketChecker` 掛鉤，對接 Border 的每區／每站路線隱藏設定與已檢票保護。
- **20.3.0 v10（最新）**：修正 `FareAdjPaymentScreen`、`TicketVendorScreen2`、`TicketVendorScreenBuyIC`、`CardChargeScreen` 與 `MtrFareUtil` 的計價／同步細節，同步更新伺服器與客戶端封包處理（SRNMGMT CDN revision 133）。

---

## 四、共同設計紅線與品質標準
- 原版 MTR／EMTR 閘機與 Metropolis 普通／IC／轉車閘機永不支援國際票種。
- 全系統不設票等／艙等、安檢門不分級、貨幣符號未設定預設 `$`。
- 全系列六款閘機獨立分色（藍／粉紫／黃／亮綠／深紅／橘），絕不撞色。
- 所有售票機、補票機與閘機彈出口均具「背包已滿防吃卡」保護。
- 五語系同步維護（`zh_hk`、`zh_tw`、`zh_cn`、`en_us`、`ja_jp`），兩模組維持 0 檔案重疊。

---

## 五、交付檔案
- `Metropolis_20.3.0-v10.jar` · 829,452 B · sha256 `95da48a3a326cbe7b6f1e1a773f4aaac750fc34f69eafec75d86c09de356dd6c`
