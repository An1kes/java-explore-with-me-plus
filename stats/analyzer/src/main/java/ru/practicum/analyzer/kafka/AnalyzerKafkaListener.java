package ru.practicum.analyzer.kafka;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import ru.practicum.analyzer.service.RecommendationDataService;
import ru.practicum.ewm.stats.avro.EventSimilarityAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

@Component
@Slf4j
@RequiredArgsConstructor
public class AnalyzerKafkaListener {

    private final RecommendationDataService dataService;

    @KafkaListener(
            topics = "${stats.kafka.topic.user-actions:stats.user-actions.v1}",
            containerFactory = "userActionKafkaListenerContainerFactory"
    )
    public void consumeUserAction(UserActionAvro action) {
        log.info("Analyzer получил действие: userId={}, eventId={}, type={}",
                action.getUserId(), action.getEventId(), action.getActionType());
        dataService.saveUserAction(action);
    }

    @KafkaListener(
            topics = "${stats.kafka.topic.events-similarity:stats.events-similarity.v1}",
            containerFactory = "similarityKafkaListenerContainerFactory"
    )
    public void consumeEventSimilarity(EventSimilarityAvro similarity) {
        log.info("Analyzer получил сходство: ({}, {}) = {}",
                similarity.getEventA(), similarity.getEventB(), similarity.getScore());
        dataService.saveEventSimilarity(similarity);
    }
}