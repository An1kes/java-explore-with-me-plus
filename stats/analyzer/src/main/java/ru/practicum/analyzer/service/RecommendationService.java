package ru.practicum.analyzer.service;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.analyzer.model.EventSimilarity;
import ru.practicum.analyzer.model.UserAction;
import ru.practicum.analyzer.repository.EventSimilarityRepository;
import ru.practicum.analyzer.repository.UserActionRepository;
import ru.practicum.stats.dashboard.InteractionsCountRequestProto;
import ru.practicum.stats.dashboard.RecommendedEventProto;
import ru.practicum.stats.dashboard.SimilarEventsRequestProto;
import ru.practicum.stats.dashboard.UserPredictionsRequestProto;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecommendationService {

    private final UserActionRepository userActionRepository;
    private final EventSimilarityRepository similarityRepository;

    @Value("${analyzer.recommendation.k-neighbors:5}")
    private int kNeighbors;

    public List<RecommendedEventProto> getSimilarEvents(SimilarEventsRequestProto request) {
        long targetEventId = request.getEventId();
        long userId = request.getUserId();
        int maxResults = request.getMaxResults();

        if (maxResults <= 0) {
            return List.of();
        }

        Set<Long> interactedEventIds = userActionRepository.findAllByUserId(userId).stream()
                .map(UserAction::getEventId)
                .collect(Collectors.toSet());

        return similarityRepository.findAllByEventId(targetEventId).stream()
                .map(es -> Map.entry(getOtherEventId(es, targetEventId), es.getScore()))
                .filter(entry -> !interactedEventIds.contains(entry.getKey()))
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(maxResults)
                .map(entry -> RecommendedEventProto.newBuilder()
                        .setEventId(entry.getKey())
                        .setScore(entry.getValue())
                        .build())
                .toList();
    }

    public List<RecommendedEventProto> getRecommendationsForUser(UserPredictionsRequestProto request) {
        long userId = request.getUserId();
        int maxResults = request.getMaxResults();

        if (maxResults <= 0) {
            return List.of();
        }

        // Все взаимодействия пользователя (eventId -> weight)
        List<UserAction> allUserActions = userActionRepository.findAllByUserId(userId);
        if (allUserActions.isEmpty()) {
            return List.of();
        }

        Map<Long, Double> userWeights = allUserActions.stream()
                .collect(Collectors.toMap(UserAction::getEventId, UserAction::getWeight));

        // Этап 1: N недавно просмотренных мероприятий
        List<Long> recentEventIds = userActionRepository
                .findAllByUserIdOrderByTimestampDesc(userId, PageRequest.of(0, maxResults))
                .stream()
                .map(UserAction::getEventId)
                .toList();

        // Похожие новые мероприятия (с которыми пользователь ещё не взаимодействовал)
        Map<Long, Double> candidateMaxSimilarity = new HashMap<>();
        for (EventSimilarity es : similarityRepository.findAllByEventIds(recentEventIds)) {
            boolean aInRecent = recentEventIds.contains(es.getEventA());
            boolean bInRecent = recentEventIds.contains(es.getEventB());

            if (aInRecent && !userWeights.containsKey(es.getEventB())) {
                candidateMaxSimilarity.merge(es.getEventB(), es.getScore(), Math::max);
            }
            if (bInRecent && !userWeights.containsKey(es.getEventA())) {
                candidateMaxSimilarity.merge(es.getEventA(), es.getScore(), Math::max);
            }
        }

        if (candidateMaxSimilarity.isEmpty()) {
            return List.of();
        }

        List<Long> topCandidates = candidateMaxSimilarity.entrySet().stream()
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(maxResults)
                .map(Map.Entry::getKey)
                .toList();

        // Этап 2: Вычисление предсказанной оценки для каждого кандидата по K ближайшим соседям
        List<EventSimilarity> candidateSimilarities = similarityRepository.findAllByEventIds(topCandidates);
        Map<Long, List<EventSimilarity>> similaritiesByCandidate = new HashMap<>();
        for (Long candidateId : topCandidates) {
            similaritiesByCandidate.put(candidateId, candidateSimilarities.stream()
                    .filter(es -> es.getEventA().equals(candidateId) || es.getEventB().equals(candidateId))
                    .toList());
        }

        return topCandidates.stream()
                .map(candidateId -> {
                    double predictedScore = predictScore(candidateId, similaritiesByCandidate.get(candidateId), userWeights);
                    return RecommendedEventProto.newBuilder()
                            .setEventId(candidateId)
                            .setScore(predictedScore)
                            .build();
                })
                .sorted(Comparator.comparingDouble(RecommendedEventProto::getScore).reversed())
                .toList();
    }

    public List<RecommendedEventProto> getInteractionsCount(InteractionsCountRequestProto request) {
        List<Long> eventIds = request.getEventIdList();
        if (eventIds.isEmpty()) {
            return List.of();
        }

        Map<Long, Double> sums = new HashMap<>();
        for (Object[] row : userActionRepository.findWeightSumsByEventIds(eventIds)) {
            Long eventId = (Long) row[0];
            Double weightSum = ((Number) row[1]).doubleValue();
            sums.put(eventId, weightSum);
        }

        return eventIds.stream()
                .distinct()
                .map(eventId -> RecommendedEventProto.newBuilder()
                        .setEventId(eventId)
                        .setScore(sums.getOrDefault(eventId, 0.0))
                        .build())
                .toList();
    }

    private double predictScore(Long candidateId,
                                List<EventSimilarity> similarities,
                                Map<Long, Double> userWeights) {
        List<Map.Entry<Double, Double>> neighbors = similarities.stream()
                .map(es -> {
                    Long neighborId = getOtherEventId(es, candidateId);
                    Double userWeight = userWeights.get(neighborId);
                    return userWeight == null ? null : Map.entry(es.getScore(), userWeight);
                })
                .filter(entry -> entry != null && entry.getKey() > 0)
                .sorted(Map.Entry.<Double, Double>comparingByKey().reversed())
                .limit(kNeighbors)
                .toList();

        if (neighbors.isEmpty()) {
            return 0.0;
        }

        double weightedSum = 0.0;
        double similaritySum = 0.0;
        for (Map.Entry<Double, Double> neighbor : neighbors) {
            double sim = neighbor.getKey();
            double rating = neighbor.getValue();
            weightedSum += sim * rating;
            similaritySum += sim;
        }

        return similaritySum == 0.0 ? 0.0 : weightedSum / similaritySum;
    }

    private long getOtherEventId(EventSimilarity es, long targetEventId) {
        return es.getEventA().equals(targetEventId) ? es.getEventB() : es.getEventA();
    }
}