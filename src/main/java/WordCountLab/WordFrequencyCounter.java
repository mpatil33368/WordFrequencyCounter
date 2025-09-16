package WordCountLab;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WordFrequencyCounter.java
 * Usage: java WordFrequencyCounter <input-file> <num-segments>
 *
 * Splits the file into N segments by approximate character ranges,
 * then adjusts segment boundaries forward to the next whitespace so words aren't cut.
 * Each segment is processed by a thread which produces a local map of word counts.
 * The main thread consolidates intermediate maps into a final map.
 */
public class WordFrequencyCounter {

    // Worker runnable which counts words in its segment and stores result in resultsMap
    static class Worker implements Runnable {
        private final String segment;
        private final int id;
        private final Map<Integer, Map<String, Integer>> resultsMap;

        public Worker(String segment, int id, Map<Integer, Map<String, Integer>> resultsMap) {
            this.segment = segment;
            this.id = id;
            this.resultsMap = resultsMap;
        }

        @Override
        public void run() {
            Map<String, Integer> localCount = new HashMap<>();
            // Split on non-word characters (this treats "don't" as ["don", "t"] — acceptable for many tasks)
            String[] tokens = segment.split("\\W+");
            for (String t : tokens) {
                if (t == null || t.isEmpty()) continue;
                String w = t.toLowerCase(Locale.ROOT);
                localCount.merge(w, 1, Integer::sum);
            }
            // Store result (thread-safe map)
            resultsMap.put(id, localCount);
            System.out.println("Thread " + id + " intermediate count: " + localCount);
        }
    }

    // Divide text into N segments, adjusting boundaries so we don't cut words in half.
    private static List<String> divideIntoSegmentsAvoidingWordSplit(String text, int n) {
        List<String> segments = new ArrayList<>(n);
        int length = text.length();
        if (n <= 0) n = 1;
        int approx = Math.max(1, length / n);
        int start = 0;

        for (int i = 0; i < n; i++) {
            if (start >= length) {
                segments.add("");
                continue;
            }
            int end;
            if (i == n - 1) {
                end = length;
            } else {
                end = Math.min(length, start + approx);
                // Move forward until a whitespace (to avoid cutting a word), but don't loop forever
                while (end < length && !Character.isWhitespace(text.charAt(end))) {
                    end++;
                }
                // If we couldn't find whitespace and end == start, extend to at least +approx to avoid empty segment
                if (end == start) {
                    end = Math.min(length, start + approx);
                }
            }
            String seg = text.substring(start, end);
            segments.add(seg);
            start = end;
        }
        return segments;
    }

    public static void main(String[] args) {
        if (args.length < 2) {
            System.out.println("Usage: java WordFrequencyCounter <filename> <num_segments>");
            return;
        }

        String filename = args[0];
        int numSegments = Integer.parseInt(args[1]);
        if (numSegments < 1) numSegments = 1;

        String text;
        try {
            text = Files.readString(Paths.get(filename));
        } catch (IOException e) {
            System.err.println("Error reading file: " + e.getMessage());
            return;
        }

        List<String> segments = divideIntoSegmentsAvoidingWordSplit(text, numSegments);

        // Thread-safe container for intermediate results
        Map<Integer, Map<String, Integer>> resultsMap = new ConcurrentHashMap<>();
        List<Thread> workers = new ArrayList<>();

        // Start worker threads
        for (int i = 0; i < segments.size(); i++) {
            Thread t = new Thread(new Worker(segments.get(i), i, resultsMap));
            workers.add(t);
            t.start();
        }

        // Wait for all threads to finish
        for (Thread t : workers) {
            try {
                t.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                System.err.println("Interrupted while waiting for threads.");
            }
        }

        // Consolidate results
        Map<String, Integer> finalCount = new TreeMap<>(); // TreeMap for sorted output
        for (int i = 0; i < segments.size(); i++) {
            Map<String, Integer> local = resultsMap.get(i);
            if (local == null) continue;
            for (Map.Entry<String, Integer> e : local.entrySet()) {
                finalCount.merge(e.getKey(), e.getValue(), Integer::sum);
            }
        }

        // Print final consolidated frequency
        System.out.println("\nFinal consolidated word frequency:");
        for (Map.Entry<String, Integer> e : finalCount.entrySet()) {
            System.out.println(e.getKey() + ": " + e.getValue());
        }
    }
}

