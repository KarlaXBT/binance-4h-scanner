import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class BinanceFuturesSwingScanner {

    // Represents a candidate for swing
    public static class SwingCandidate {
        String symbol;
        double lastPrice;
        double change3D;
        double change1D;
        double tightnessRatio;
        double distanceFromHigh; // distance from recent 3D high
        double volume24h;
        boolean breakoutAlert;

        public SwingCandidate(String symbol, double lastPrice, double change3D,
                              double change1D, double tightnessRatio, double distanceFromHigh,
                              double volume24h, double high, double low) {
            this.symbol = symbol;
            this.lastPrice = lastPrice;
            this.change3D = change3D;
            this.change1D = change1D;
            this.tightnessRatio = tightnessRatio;
            this.distanceFromHigh = distanceFromHigh;
            this.volume24h = volume24h;
            // breakoutAlert: price near top of consolidation range (upper 10%)
            this.breakoutAlert = lastPrice >= high - 0.1 * (high - low);
        }
    }

    // Fetch JSON from URL (exchangeInfo, ticker, etc.)
    public static JSONObject fetchJson(String urlStr) throws IOException, JSONException {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(5000);

        BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return new JSONObject(sb.toString());
    }

    // Fetch klines
    public static JSONArray fetchKlines(String symbol, String interval, int limit)
            throws IOException, JSONException {
        String url = String.format(
                "https://fapi.binance.com/fapi/v1/klines?symbol=%s&interval=%s&limit=%d",
                symbol, interval, limit);
        BufferedReader br = new BufferedReader(new InputStreamReader(new URL(url).openStream()));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return new JSONArray(sb.toString());
    }

    // Fetch all USDT-margined futures symbols
    public static List<String> fetchFuturesSymbols(boolean perpetualOnly) throws IOException, JSONException {
        JSONObject info = fetchJson("https://fapi.binance.com/fapi/v1/exchangeInfo");
        JSONArray symbols = info.getJSONArray("symbols");
        List<String> list = new ArrayList<>();
        for (int i = 0; i < symbols.length(); i++) {
            JSONObject s = symbols.getJSONObject(i);
            if ("USDT".equals(s.getString("quoteAsset"))
                    && "TRADING".equals(s.getString("status"))
                    && (!perpetualOnly || "PERPETUAL".equals(s.getString("contractType")))) {
                list.add(s.getString("symbol"));
            }
        }
        return list;
    }

    // Fetch 24h quote volume in USDT
    public static double fetch24hVolume(String symbol) throws IOException, JSONException {
        String url = String.format("https://fapi.binance.com/fapi/v1/ticker/24hr?symbol=%s", symbol);
        JSONObject ticker = fetchJson(url);
        return ticker.getDouble("quoteVolume");
    }

    // Calculate ATR from klines for tightness calculation
    public static double calculateATR(JSONArray klines) {
        double atr = 0;
        for (int i = 1; i < klines.length(); i++) {
            JSONArray k = klines.getJSONArray(i);
            JSONArray pk = klines.getJSONArray(i - 1);
            double high = k.getDouble(2);
            double low = k.getDouble(3);
            double prevClose = pk.getDouble(4);
            double tr = Math.max(high - low, Math.max(Math.abs(high - prevClose), Math.abs(low - prevClose)));
            atr += tr;
        }
        return klines.length() > 1 ? atr / (klines.length() - 1) : 0.0001;
    }

    // Process a single symbol
    public static SwingCandidate processSymbol(String symbol, int lookbackHours,
                                               double min3DChange, double maxTightness,
                                               double minVolume, double maxDistanceFromHigh) {
        try {
            JSONArray klines = fetchKlines(symbol, "1h", lookbackHours);
            if (klines.length() < 2) return null;

            // Calculate high and low over the lookback period
            double high = Double.MIN_VALUE;
            double low = Double.MAX_VALUE;
            for (int i = 0; i < klines.length(); i++) {
                JSONArray k = klines.getJSONArray(i);
                high = Math.max(high, k.getDouble(2));
                low = Math.min(low, k.getDouble(3));
            }

            double atr = calculateATR(klines);
            double tightnessRatio = (high - low) / (atr == 0 ? 0.0001 : atr);

            double lastPrice = klines.getJSONArray(klines.length() - 1).getDouble(4);

            // 1D and 3D price change (%)
            double price1D = klines.getJSONArray(Math.max(0, klines.length() - 24 - 1)).getDouble(4);
            double change1D = (lastPrice - price1D) / price1D * 100;

            double price3D = klines.getJSONArray(0).getDouble(4);
            double change3D = (lastPrice - price3D) / price3D * 100;

            // Distance from 3D high (for upper consolidation)
            double distanceFromHigh = (high - lastPrice) / (high - low) * 100;

            // 24h volume
            double volume24h = fetch24hVolume(symbol);

            // --- Filters ---
            if (change3D < min3DChange) return null;                  // strong upward move
            if (tightnessRatio > maxTightness) return null;           // consolidation tightness
            if (volume24h < minVolume) return null;                  // avoid illiquid coins
            if (distanceFromHigh > maxDistanceFromHigh) return null;  // price near top of move

            // Passed all filters → candidate
            return new SwingCandidate(symbol, lastPrice, change3D, change1D, tightnessRatio,
                    distanceFromHigh, volume24h, high, low);

        } catch (Exception e) {
            System.err.println("Error " + symbol + ": " + e.getMessage());
            return null;
        }
    }

    public static void main(String[] args) throws Exception {
        // --- User settings ---
        boolean perpetualOnly = true;       // scan only perpetual futures
        int lookbackHours = 72;             // last 72 hours (~3 days)
        double min3DChange = 3;             // minimum 3-day gain %
        double maxTightness = 15;           // maximum tightness ratio
        double minVolume = 20_000_000;       // minimum 24h volume in USDT
        double maxDistanceFromHigh = 35;    // max % distance from 3D high (upper consolidation)

        // --- Fetch symbols ---
        List<String> symbols = fetchFuturesSymbols(perpetualOnly);
        System.out.println("Futures USDT symbols found: " + symbols.size());

        List<SwingCandidate> results = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(16);
        List<Future<?>> tasks = new ArrayList<>();

        // --- Process all symbols in parallel ---
        for (String sym : symbols) {
            tasks.add(pool.submit(() -> {
                SwingCandidate c = processSymbol(sym, lookbackHours, min3DChange, maxTightness,
                        minVolume, maxDistanceFromHigh);
                if (c != null) results.add(c);
            }));
        }
        for (Future<?> t : tasks) t.get();
        pool.shutdown();

        // --- Sort: tightest consolidation first, then highest 3D change ---
        results.sort(Comparator
                .comparingDouble((SwingCandidate c) -> c.tightnessRatio)
                .thenComparingDouble(c -> -c.change3D));

        // --- Output CSV ---
        try (PrintWriter pw = new PrintWriter("binance_futures_swing.csv")) {
            pw.println("Symbol,LastPrice,Change3D,Change1D,TightnessRatio,DistanceFromHigh%,Volume24h,Breakout");
            for (SwingCandidate c : results) {
                pw.printf("%s,%.6f,%.2f,%.2f,%.3f,%.2f,%.0f,%b%n",
                        c.symbol, c.lastPrice, c.change3D, c.change1D, c.tightnessRatio,
                        c.distanceFromHigh, c.volume24h, c.breakoutAlert);
            }
        }
        System.out.println("Filtered swing scan complete. CSV saved.");
    }
}
