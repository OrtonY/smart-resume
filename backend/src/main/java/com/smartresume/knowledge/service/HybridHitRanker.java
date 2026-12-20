package com.smartresume.knowledge.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure ranking stage for hybrid retrieval: Reciprocal Rank Fusion, content dedupe and a
 * per-source diversity cap with backfill. Kept free of JDBC/Spring so ranking behavior can be
 * unit-tested deterministically.
 */
final class HybridHitRanker {

    static final int DEFAULT_RRF_K = 60;
    static final double DEFAULT_LEXICAL_WEIGHT_WITH_VECTOR = 0.8;

    record Candidate(
        long id,
        String kbId,
        String sourceType,
        String sourceRef,
        String content,
        String metadataJson,
        double similarity
    ) {
    }

    record Ranked(Candidate candidate, double score) {
    }

    private final int rrfK;
    private final double lexicalWeightWithVector;
    private final int maxHitsPerSource;

    HybridHitRanker(int rrfK, double lexicalWeightWithVector, int maxHitsPerSource) {
        this.rrfK = Math.max(1, rrfK);
        this.lexicalWeightWithVector = lexicalWeightWithVector;
        this.maxHitsPerSource = Math.max(1, maxHitsPerSource);
    }

    /**
     * Fuses already ranked and filtered candidate lists. Both inputs are ordered best-first;
     * vector candidates are expected to be filtered by similarity floor before calling.
     */
    List<Ranked> rank(List<Candidate> vectorCandidates, List<Candidate> lexicalCandidates, int limit) {
        List<Candidate> vectors = vectorCandidates == null ? List.of() : vectorCandidates;
        List<Candidate> lexicals = lexicalCandidates == null ? List.of() : lexicalCandidates;
        if (limit <= 0 || (vectors.isEmpty() && lexicals.isEmpty())) {
            return List.of();
        }
        boolean vectorActive = !vectors.isEmpty();
        Map<Long, Candidate> candidates = new LinkedHashMap<>();
        Map<Long, Double> scores = new HashMap<>();
        for (int i = 0; i < vectors.size(); i++) {
            Candidate candidate = vectors.get(i);
            candidates.putIfAbsent(candidate.id(), candidate);
            scores.merge(candidate.id(), 1.0 / (rrfK + i + 1), Double::sum);
        }
        double lexicalWeight = vectorActive ? lexicalWeightWithVector : 1.0;
        for (int i = 0; i < lexicals.size(); i++) {
            Candidate candidate = lexicals.get(i);
            candidates.putIfAbsent(candidate.id(), candidate);
            scores.merge(candidate.id(), lexicalWeight / (rrfK + i + 1), Double::sum);
        }
        List<Ranked> sorted = candidates.values().stream()
            .map(candidate -> new Ranked(candidate, scores.getOrDefault(candidate.id(), 0.0)))
            .sorted(Comparator.comparingDouble(Ranked::score).reversed()
                .thenComparingLong(ranked -> ranked.candidate().id()))
            .toList();

        List<Ranked> selected = new ArrayList<>(Math.min(limit, sorted.size()));
        List<Ranked> cappedOverflow = new ArrayList<>();
        Set<String> seenContent = new HashSet<>();
        Map<String, Integer> perSource = new HashMap<>();
        for (Ranked ranked : sorted) {
            if (!seenContent.add(normalizedContent(ranked.candidate().content()))) {
                continue;
            }
            String sourceKey = sourceKey(ranked.candidate());
            int count = perSource.getOrDefault(sourceKey, 0);
            if (count >= maxHitsPerSource) {
                cappedOverflow.add(ranked);
                continue;
            }
            perSource.put(sourceKey, count + 1);
            selected.add(ranked);
            if (selected.size() >= limit) {
                return selected;
            }
        }
        // Diversity first, then backfill remaining slots with the best capped candidates so
        // recall does not collapse when the knowledge base only has a few sources.
        for (Ranked ranked : cappedOverflow) {
            if (selected.size() >= limit) {
                break;
            }
            selected.add(ranked);
        }
        return selected;
    }

    private String normalizedContent(String content) {
        if (content == null) {
            return "";
        }
        return content.replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    private String sourceKey(Candidate candidate) {
        String sourceRef = candidate.sourceRef();
        if (sourceRef != null && !sourceRef.isBlank()) {
            return sourceRef;
        }
        return Long.toString(candidate.id());
    }
}
