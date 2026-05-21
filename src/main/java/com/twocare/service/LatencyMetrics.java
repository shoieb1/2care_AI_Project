package com.twocare.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Latency Metrics — tracks per-request pipeline stage timings
 * and provides aggregated statistics for the /api/latency endpoint.
 */
@Service
@Slf4j
public class LatencyMetrics {

    private static final int MAX_RECORDS = 200;

    private final ConcurrentLinkedDeque<LatencyRecord> records = new ConcurrentLinkedDeque<>();

    public record LatencyRecord(
            long timestamp,
            long sttMs,
            long llmMs,
            long ttsMs,
            long totalMs,
            boolean metTarget
    ) {}

    /**
     * Record a single request's latency breakdown.
     */
    public void record(long sttMs, long llmMs, long ttsMs) {
        long total = sttMs + llmMs + ttsMs;
        boolean met = total <= 450;
        LatencyRecord rec = new LatencyRecord(System.currentTimeMillis(), sttMs, llmMs, ttsMs, total, met);
        records.addLast(rec);

        // Evict oldest if over limit
        while (records.size() > MAX_RECORDS) {
            records.pollFirst();
        }

        log.info("📊 Latency recorded — STT: {}ms | LLM: {}ms | TTS: {}ms | Total: {}ms | Target {}",
                sttMs, llmMs, ttsMs, total, met ? "✓ MET" : "✗ EXCEEDED");
    }

    /**
     * Get the last recorded latency (for real-time display).
     */
    public Optional<LatencyRecord> getLastRecord() {
        return Optional.ofNullable(records.peekLast());
    }

    /**
     * Get aggregated latency statistics.
     */
    public Map<String, Object> getAggregates() {
        List<LatencyRecord> snapshot = new ArrayList<>(records);
        if (snapshot.isEmpty()) {
            return Map.of(
                    "count", 0,
                    "avg_total", 0, "avg_stt", 0, "avg_llm", 0, "avg_tts", 0,
                    "min_total", 0, "max_total", 0,
                    "target_ms", 450, "target_met_pct", 0.0
            );
        }

        long sumTotal = 0, sumStt = 0, sumLlm = 0, sumTts = 0;
        long minTotal = Long.MAX_VALUE, maxTotal = 0;
        int metCount = 0;

        for (LatencyRecord r : snapshot) {
            sumTotal += r.totalMs();
            sumStt += r.sttMs();
            sumLlm += r.llmMs();
            sumTts += r.ttsMs();
            minTotal = Math.min(minTotal, r.totalMs());
            maxTotal = Math.max(maxTotal, r.totalMs());
            if (r.metTarget()) metCount++;
        }

        int n = snapshot.size();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("count", n);
        result.put("avg_total", sumTotal / n);
        result.put("avg_stt", sumStt / n);
        result.put("avg_llm", sumLlm / n);
        result.put("avg_tts", sumTts / n);
        result.put("min_total", minTotal);
        result.put("max_total", maxTotal);
        result.put("target_ms", 450);
        result.put("target_met_pct", Math.round((metCount * 100.0 / n) * 10.0) / 10.0);

        // Last 5 records for detail
        List<Map<String, Object>> recent = new ArrayList<>();
        int start = Math.max(0, snapshot.size() - 5);
        for (int i = start; i < snapshot.size(); i++) {
            LatencyRecord r = snapshot.get(i);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("total_ms", r.totalMs());
            entry.put("stt_ms", r.sttMs());
            entry.put("llm_ms", r.llmMs());
            entry.put("tts_ms", r.ttsMs());
            entry.put("met_target", r.metTarget());
            recent.add(entry);
        }
        result.put("recent", recent);
        return result;
    }
}
