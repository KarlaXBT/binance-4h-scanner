import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class BinanceFuturesSwingScanner {

    static class Candidate {
        String symbol;
        int bullishImpulse;
        double consolidationRatio;
        double driftRatio;

        Candidate(String symbol, int bullishImpulse,
                  double consolidationRatio, double driftRatio) {
            this.symbol = symbol;
            this.bullishImpulse = bullishImpulse;
            this.consolidationRatio = consolidationRatio;
            this.driftRatio = driftRatio;
        }
    }

    // -------------------- API HELPERS --------------------

    static JSONArray fetchKlines(String symbol, String interval, int limit) throws Exception {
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

    static JSONObject fetchJson(String url) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(new URL(url).openStream()));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return new JSONObject(sb.toString());
    }

    static List<String> fetchFuturesSymbols() throws Exception {
        JSONObject info = fetchJson("https://fapi.binance.com/fapi/v1/exchangeInfo");
        JSONArray arr = info.getJSONArray("symbols");
        List<String> list = new ArrayList<>();

        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.getJSONObject(i);
            if ("USDT".equals(s.getString("quoteAsset"))
                    && "PERPETUAL".equals(s.getString("contractType"))
                    && "TRADING".equals(s.getString("status"))) {
                list.add(s.getString("symbol"));
            }
        }
        return list;
    }

    // -------------------- CORE LOGIC --------------------

    static Candidate processSymbol(String symbol) {
        try {
            // 12 x 4H candles = impulse + consolidation
            JSONArray k = fetchKlines(symbol, "4h", 12);
            if (k.length() < 12) return null;

            // ---------- IMPULSE (first 8 candles)
            int bullish = 0;
            double impulseHigh = Double.MIN_VALUE;
            double impulseLow = Double.MAX_VALUE;

            for (int i = 0; i < 8; i++) {
                JSONArray c = k.getJSONArray(i);
                double open = c.getDouble(1);
                double close = c.getDouble(4);
                double high = c.getDouble(2);
                double low = c.getDouble(3);

                if (close > open) bullish++;
                impulseHigh = Math.max(impulseHigh, high);
                impulseLow = Math.min(impulseLow, low);
            }

            // Generic bullish momentum (not perfection)
            if (bullish < 5) return null;

            double impulseRange = impulseHigh - impulseLow;
            if (impulseRange <= 0) return null;

            // ---------- CONSOLIDATION (last 4 candles)
            double consHigh = Double.MIN_VALUE;
            double consLow = Double.MAX_VALUE;

            for (int i = 8; i < 12; i++) {
                JSONArray c = k.getJSONArray(i);
                consHigh = Math.max(consHigh, c.getDouble(2));
                consLow = Math.min(consLow, c.getDouble(3));
            }

            double consRange = consHigh - consLow;
            double rangeRatio = consRange / impulseRange;

            // Flexible range
            if (rangeRatio > 0.55) return null;

            // ---------- Drift check (no trend continuation)
            double firstClose = k.getJSONArray(8).getDouble(4);
            double lastClose = k.getJSONArray(11).getDouble(4);
            double driftRatio = Math.abs(lastClose - firstClose) / impulseRange;

            if (driftRatio > 0.25) return null;

            // ---------- Overlap = balance
            int overlaps = 0;
            for (int i = 9; i < 12; i++) {
                JSONArray prev = k.getJSONArray(i - 1);
                JSONArray curr = k.getJSONArray(i);

                double prevHigh = prev.getDouble(2);
                double prevLow = prev.getDouble(3);
                double currHigh = curr.getDouble(2);
                double currLow = curr.getDouble(3);

                if (currLow <= prevHigh && currHigh >= prevLow) overlaps++;
            }

            if (overlaps < 2) return null;

            return new Candidate(symbol, bullish, rangeRatio, driftRatio);

        } catch (Exception e) {
            return null;
        }
    }

    // -------------------- MAIN --------------------

    public static void main(String[] args) throws Exception {

        List<String> symbols = fetchFuturesSymbols();
        ExecutorService pool = Executors.newFixedThreadPool(16);
        List<Future<Candidate>> tasks = new ArrayList<>();

        for (String s : symbols) {
            tasks.add(pool.submit(() -> processSymbol(s)));
        }

        pool.shutdown();

        List<Candidate> results = new ArrayList<>();
        for (Future<Candidate> f : tasks) {
            Candidate c = f.get();
            if (c != null) results.add(c);
        }

        results.sort(Comparator.comparingDouble(c -> c.consolidationRatio));

        try (PrintWriter pw = new PrintWriter("4h_impulse_consolidation.csv")) {
            pw.println("Symbol,BullishImpulse,ConsolidationRatio,DriftRatio");
            for (Candidate c : results) {
                pw.printf("%s,%d,%.3f,%.3f%n",
                        c.symbol, c.bullishImpulse,
                        c.consolidationRatio, c.driftRatio);
            }
        }

        System.out.println("Scan complete. Matches: " + results.size());
    }
}
