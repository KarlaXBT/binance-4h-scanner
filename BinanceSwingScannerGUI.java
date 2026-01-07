import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.PrintWriter;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.*;
import java.net.*;
import java.io.*;
import org.json.*;

public class BinanceSwingScannerGUI extends JFrame {

    // ===== GUI components =====
    private JComboBox<String> intervalBox;
    private JComboBox<String> volumeBox;
    private JTextField impulseField, consField;
    private JTextField minImpulseField, maxConsField, minLocField;
    private JTextField minVolumeIncreaseField;
    private JButton scanButton, exportSymbolsButton;
    private JTable resultsTable;
    private DefaultTableModel tableModel;
    private JProgressBar progressBar;

    // ===== Data =====
    private List<SwingCandidate> results = Collections.synchronizedList(new ArrayList<>());

    // ===== Constructor =====
    public BinanceSwingScannerGUI() {
        setTitle("Binance Futures Swing & Day Scanner");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1150, 650);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(5, 5));

        // ===== Top panel =====
        JPanel topPanel = new JPanel();
        topPanel.setLayout(new BoxLayout(topPanel, BoxLayout.Y_AXIS));

        // ===== Row 1 =====
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));

        intervalBox = new JComboBox<>(new String[]{
                "1d", "12h", "4h", "2h", "1h", "30m", "15m", "5m",
        });

        impulseField = new JTextField("12", 4);
        consField = new JTextField("6", 4);

        volumeBox = new JComboBox<>(new String[]{
                "5M", "10M", "20M", "30M", "40M", "50M"
        });
        volumeBox.setSelectedItem("50M");

        row1.add(new JLabel("Interval:"));
        row1.add(intervalBox);
        row1.add(new JLabel("Impulse candles:"));
        row1.add(impulseField);
        row1.add(new JLabel("Consolidation candles:"));
        row1.add(consField);
        row1.add(new JLabel("Min 24h Volume:"));
        row1.add(volumeBox);

        // ===== Row 2 =====
        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));

        minImpulseField = new JTextField("8", 4);
        maxConsField = new JTextField("0.6", 4);
        minLocField = new JTextField("0.65", 4);
        minVolumeIncreaseField = new JTextField("1.2", 4);

        scanButton = new JButton("Scan");
        exportSymbolsButton = new JButton("Export Symbols (.txt)");

        row2.add(new JLabel("Min Impulse %:"));
        row2.add(minImpulseField);
        row2.add(new JLabel("Max Cons Ratio:"));
        row2.add(maxConsField);
        row2.add(new JLabel("Min Location:"));
        row2.add(minLocField);
        row2.add(new JLabel("Min Vol Increase:"));
        row2.add(minVolumeIncreaseField);
        row2.add(scanButton);
        row2.add(exportSymbolsButton);

        topPanel.add(row1);
        topPanel.add(row2);
        add(topPanel, BorderLayout.NORTH);

        // ===== Table =====
        String[] columns = {
                "Symbol", "LastPrice", "Impulse%",
                "Consolidation%", "LocationScore", "Volume24h"
        };

        tableModel = new DefaultTableModel(columns, 0);
        resultsTable = new JTable(tableModel);
        resultsTable.setRowHeight(22);

        add(new JScrollPane(resultsTable), BorderLayout.CENTER);

        // ===== Progress =====
        progressBar = new JProgressBar();
        progressBar.setStringPainted(true);
        add(progressBar, BorderLayout.SOUTH);

        // ===== Actions =====
        scanButton.addActionListener(e -> startScan());
        exportSymbolsButton.addActionListener(e -> exportSymbolsTXT());

        setVisible(true);
    }

    // ===== Helpers =====
    private double parseVolume(String value) {
        return Double.parseDouble(value.replace("M", "")) * 1_000_000;
    }

    // ===== Scan =====
    private void startScan() {
        scanButton.setEnabled(false);
        tableModel.setRowCount(0);
        results.clear();

        String interval = (String) intervalBox.getSelectedItem();
        int impulseCandles = Integer.parseInt(impulseField.getText());
        int consCandles = Integer.parseInt(consField.getText());
        double minVolume = parseVolume((String) volumeBox.getSelectedItem());
        double minImpulsePct = Double.parseDouble(minImpulseField.getText());
        double maxConsRatio = Double.parseDouble(maxConsField.getText());
        double minLocation = Double.parseDouble(minLocField.getText());
        double minVolIncrease = Double.parseDouble(minVolumeIncreaseField.getText());

        SwingWorker<Void, SwingCandidate> worker = new SwingWorker<>() {

            @Override
            protected Void doInBackground() throws Exception {
                List<String> symbols = fetchSymbols();
                ExecutorService pool = Executors.newFixedThreadPool(6);
                CountDownLatch latch = new CountDownLatch(symbols.size());

                for (String s : symbols) {
                    pool.submit(() -> {
                        try {
                            SwingCandidate c = processSymbol(
                                    s, interval,
                                    impulseCandles, consCandles, minVolume,
                                    minImpulsePct, maxConsRatio, minLocation,
                                    minVolIncrease
                            );
                            if (c != null) {
                                results.add(c);
                                publish(c);
                            }
                        } finally {
                            latch.countDown();
                        }
                    });
                }

                latch.await();
                pool.shutdown();
                return null;
            }

            @Override
            protected void process(List<SwingCandidate> chunks) {
                for (SwingCandidate c : chunks) {
                    tableModel.addRow(new Object[]{
                            c.symbol,
                            c.lastPrice,
                            String.format("%.2f", c.impulseMovePct),
                            String.format("%.2f", c.consolidationRangePct),
                            String.format("%.2f", c.locationScore),
                            String.format("%.0f", c.volume24h)
                    });
                }
                progressBar.setString("Found " + results.size() + " candidates...");
            }

            @Override
            protected void done() {
                scanButton.setEnabled(true);
                progressBar.setString("Scan complete. Total: " + results.size());
            }
        };

        worker.execute();
    }

    // ===== Export =====
    private void exportSymbolsTXT() {
        if (results.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No results to export.");
            return;
        }

        JFileChooser chooser = new JFileChooser();
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try (PrintWriter pw = new PrintWriter(chooser.getSelectedFile())) {
                for (SwingCandidate c : results) pw.println(c.symbol);
                JOptionPane.showMessageDialog(this, "Exported successfully.");
            } catch (Exception e) {
                JOptionPane.showMessageDialog(this, e.getMessage());
            }
        }
    }

    // ===== Candidate =====
    public static class SwingCandidate {
        String symbol;
        double lastPrice;
        double impulseMovePct;
        double consolidationRangePct;
        double locationScore;
        double volume24h;

        public SwingCandidate(String s, double p, double i, double c, double l, double v) {
            symbol = s;
            lastPrice = p;
            impulseMovePct = i;
            consolidationRangePct = c;
            locationScore = l;
            volume24h = v;
        }
    }

    // ===== Binance API =====
    public static List<String> fetchSymbols() throws Exception {
        JSONObject info = fetchJson("https://fapi.binance.com/fapi/v1/exchangeInfo");
        JSONArray arr = info.getJSONArray("symbols");
        List<String> out = new ArrayList<>();

        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.getJSONObject(i);
            if ("USDT".equals(s.getString("quoteAsset"))
                    && "TRADING".equals(s.getString("status"))
                    && "PERPETUAL".equals(s.getString("contractType"))) {
                out.add(s.getString("symbol"));
            }
        }
        return out;
    }

    public static JSONObject fetchJson(String url) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(new URL(url).openStream()));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return new JSONObject(sb.toString());
    }

    public static JSONArray fetchKlines(String symbol, String interval, int limit) throws Exception {
        String url = String.format(
                "https://fapi.binance.com/fapi/v1/klines?symbol=%s&interval=%s&limit=%d",
                symbol, interval, limit
        );
        BufferedReader br = new BufferedReader(new InputStreamReader(new URL(url).openStream()));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return new JSONArray(sb.toString());
    }

    public static double fetch24hQuoteVolume(String symbol) throws Exception {
        JSONObject obj = fetchJson(
                "https://fapi.binance.com/fapi/v1/ticker/24hr?symbol=" + symbol
        );
        return obj.getDouble("quoteVolume");
    }

    // ===== Core Logic =====
    public static SwingCandidate processSymbol(
            String symbol, String interval,
            int impulseCandles, int consCandles, double minVolume,
            double minImpulsePct, double maxConsRatio, double minLocation,
            double minVolIncrease
    ) {
        try {
            double volume24h = fetch24hQuoteVolume(symbol);
            if (volume24h < minVolume) return null;

            int total = impulseCandles + consCandles;
            JSONArray klines = fetchKlines(symbol, interval, total);
            if (klines.length() < total) return null;

            int bullish = 0;
            double impulseHigh = Double.MIN_VALUE;
            double impulseLow = Double.MAX_VALUE;

            double firstHalfVol = 0;
            double secondHalfVol = 0;
            int half = impulseCandles / 2;

            for (int i = 0; i < impulseCandles; i++) {
                JSONArray k = klines.getJSONArray(i);

                double open = k.getDouble(1);
                double close = k.getDouble(4);
                double high = k.getDouble(2);
                double low = k.getDouble(3);
                double vol = k.getDouble(7); // quote volume

                if (close > open) bullish++;

                impulseHigh = Math.max(impulseHigh, high);
                impulseLow = Math.min(impulseLow, low);

                if (i < half) firstHalfVol += vol;
                else secondHalfVol += vol;
            }

            if (bullish / (double) impulseCandles < 0.6) return null;
            if (secondHalfVol < firstHalfVol * minVolIncrease) return null;

            double impulsePct = (impulseHigh - impulseLow) / impulseLow * 100;
            if (impulsePct < minImpulsePct) return null;

            double consHigh = Double.MIN_VALUE;
            double consLow = Double.MAX_VALUE;

            for (int i = impulseCandles; i < total; i++) {
                JSONArray k = klines.getJSONArray(i);
                consHigh = Math.max(consHigh, k.getDouble(2));
                consLow = Math.min(consLow, k.getDouble(3));
            }

            double consPct = (consHigh - consLow) / impulseLow * 100;
            if (consPct > impulsePct * maxConsRatio) return null;

            double consMid = (consHigh + consLow) / 2;
            double location = (consMid - impulseLow) / (impulseHigh - impulseLow);
            if (location < minLocation) return null;

            double lastPrice = klines.getJSONArray(total - 1).getDouble(4);

            return new SwingCandidate(
                    symbol, lastPrice, impulsePct, consPct, location, volume24h
            );

        } catch (Exception e) {
            return null;
        }
    }

    // ===== Main =====
    public static void main(String[] args) {
        SwingUtilities.invokeLater(BinanceSwingScannerGUI::new);
    }
}
