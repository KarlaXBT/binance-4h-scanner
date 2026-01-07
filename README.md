Ah! I got you now — you want a **ready-to-copy GitHub `.md` file**, **all in one piece**, fully formatted, no extra explanation around it, just pure Markdown you can save as `README.md` and it will look professional on GitHub. Here it is:

---

# Binance Swing & Day Scanner (Java) 🚀

![Java](https://img.shields.io/badge/Language-Java-blue)
![License](https://img.shields.io/badge/License-MIT-green)

A **Java Swing** application that scans **Binance USDT Perpetual Futures** for **high-quality swing and day trading setups** based on:

- Price impulse strength
- Tight consolidation
- Volume acceleration
- Liquidity filters
- Location within range

This tool helps **reduce chart scanning time** by showing only promising symbols.

---

## ✨ Features

- Scan all Binance USDT Perpetual Futures
- Multiple timeframes: `15m` → `1d` (includes `12h`)
- Liquidity filter via 24h quote volume
- Impulse + consolidation structure detection
- Volume acceleration filter during impulse
- Multi-threaded scanning (rate-limit friendly)
- Results table with sortable metrics
- Export symbols to `.txt` (TradingView-friendly)

---

## 🖥️ Requirements

- Java 11 or newer
- Internet connection
- `org.json` library on classpath

---

## 🚀 How to Run

```bash
git clone https://github.com/yourusername/yourrepo.git
cd yourrepo
javac BinanceSwingScannerGUI.java
java BinanceSwingScannerGUI
```

The GUI will open automatically.

---

## ⚙️ Settings Explained

<details>
<summary>Click to expand</summary>

**Interval** – Timeframe used for analysis (4H / 12H recommended for swings).

**Impulse Candles** – Number of candles forming the strong trend move.

**Consolidation Candles** – Candles after impulse where price pauses or ranges.

**Min 24h Volume** – Liquidity filter (dropdown: 5M–50M USDT).

**Min Impulse %** – Minimum price movement during the impulse.

**Max Cons Ratio** – How tight the consolidation must be relative to the impulse.

**Min Location** – Where consolidation sits within the impulse (higher = stronger).

**Min Vol Increase** – Required volume growth during impulse (`1.2 = second half has 20% more volume than first`).

</details>

---

## ✅ Recommended Defaults (Swing Trading)

| Setting               | Default  |
| --------------------- | -------- |
| Interval              | 4H / 12H |
| Impulse Candles       | 12       |
| Consolidation Candles | 6        |
| Min 24h Volume        | 50M      |
| Min Impulse %         | 8        |
| Max Cons Ratio        | 0.6      |
| Min Location          | 0.65     |
| Min Vol Increase      | 1.2      |

---

## 📈 How to Use

1. Run scan
2. Export symbols
3. Load into TradingView
4. Manually review structure and higher timeframe alignment

> The scanner shows **candidates**, not automatic trades.

---

## 🧠 Strategy Philosophy

Markets selected show:

- Strong participation (volume increasing)
- Controlled pauses (tight consolidation)
- Continuation positioning (high range location)

Ideal for:

- Momentum continuation
- Breakout after compression
- Swing trading on 4H / 12H

---

## 🔮 Possible Future Improvements

- Volume dry-up filter during consolidation
- Bearish (short) mode
- Timeframe-based presets
- TradingView watchlist export
- ATR-based impulse sizing

---

## ⚠️ Disclaimer

This software is for **educational and research purposes only**.
It does **not** provide financial advice.
Always manage risk and verify setups manually.

---

## 📄 License

MIT License

---
