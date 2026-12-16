package ru.practicum.aggregator.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.avro.specific.SpecificRecordBase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import ru.practicum.ewm.stats.avro.ActionTypeAvro;
import ru.practicum.ewm.stats.avro.EventSimilarityAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
@RequiredArgsConstructor
public class SimilarityService {

    private final KafkaTemplate<String, SpecificRecordBase> kafkaTemplate;

    @Value("${stats.kafka.topic.events-similarity:stats.events-similarity.v1}")
    private String topicSimilarity;

    // Матрица максимальных весов: Map<EventId, Map<UserId, Weight>>
    private final Map<Long, Map<Long, Double>> eventUserWeights = new ConcurrentHashMap<>();

    // Суммы весов каждого мероприятия: S_a
    private final Map<Long, Double> eventWeightsSums = new ConcurrentHashMap<>();

    // Суммы минимальных весов для пар мероприятий: S_min(A, B), где ключ1 < ключ2
    private final Map<Long, Map<Long, Double>> minWeightsSums = new ConcurrentHashMap<>();

    public synchronized void processUserAction(UserActionAvro action) {
        long userId = action.getUserId();
        long eventA = action.getEventId();
        double newWeight = getActionWeight(action.getActionType());

        Map<Long, Double> userWeightsForA = eventUserWeights.computeIfAbsent(eventA, k -> new ConcurrentHashMap<>());
        double oldWeight = userWeightsForA.getOrDefault(userId, 0.0);

        // Если действие не превышает уже зафиксированный максимальный вес - пропускаем
        if (newWeight <= oldWeight) {
            log.debug("Действие пропущено: новый вес {} <= старый {}", newWeight, oldWeight);
            return;
        }

        // Обновляем максимальный вес и сумму S_A
        userWeightsForA.put(userId, newWeight);
        double weightDiff = newWeight - oldWeight;
        double sA = eventWeightsSums.merge(eventA, weightDiff, Double::sum);

        Instant now = action.getTimestamp();

        // Проходим по всем остальным мероприятиям B:
        // даже если текущий userId не трогал B, изменение S_A меняет сходство для пар с ненулевым S_min
        for (Map.Entry<Long, Map<Long, Double>> entry : eventUserWeights.entrySet()) {
            long eventB = entry.getKey();
            if (eventB == eventA) {
                continue;
            }

            Double weightB = entry.getValue().get(userId);
            if (weightB != null && weightB > 0) {
                double oldMin = Math.min(oldWeight, weightB);
                double newMin = Math.min(newWeight, weightB);
                double minDiff = newMin - oldMin;
                if (minDiff > 0) {
                    updateMinSum(eventA, eventB, minDiff);
                }
            }

            double sMin = getMinSum(eventA, eventB);
            double sB = eventWeightsSums.getOrDefault(eventB, 0.0);

            if (sMin > 0 && sA > 0 && sB > 0) {
                double similarity = sMin / (Math.sqrt(sA) * Math.sqrt(sB));

                long first = Math.min(eventA, eventB);
                long second = Math.max(eventA, eventB);

                EventSimilarityAvro similarityAvro = EventSimilarityAvro.newBuilder()
                        .setEventA(first)
                        .setEventB(second)
                        .setScore(similarity)
                        .setTimestamp(now)
                        .build();

                kafkaTemplate.send(topicSimilarity, first + "_" + second, similarityAvro);
                log.info("Рассчитано сходство ({}, {}) = {}", first, second, similarity);
            }
        }
    }

    private void updateMinSum(long eventA, long eventB, double diff) {
        long first = Math.min(eventA, eventB);
        long second = Math.max(eventA, eventB);

        minWeightsSums
                .computeIfAbsent(first, e -> new ConcurrentHashMap<>())
                .merge(second, diff, Double::sum);
    }

    private double getMinSum(long eventA, long eventB) {
        long first = Math.min(eventA, eventB);
        long second = Math.max(eventA, eventB);

        Map<Long, Double> inner = minWeightsSums.get(first);
        return inner == null ? 0.0 : inner.getOrDefault(second, 0.0);
    }

    private double getActionWeight(ActionTypeAvro actionType) {
        return switch (actionType) {
            case VIEW -> 0.4;
            case REGISTER -> 0.8;
            case LIKE -> 1.0;
        };
    }
}