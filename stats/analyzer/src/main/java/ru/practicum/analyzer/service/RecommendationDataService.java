package ru.practicum.analyzer.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.analyzer.model.EventSimilarity;
import ru.practicum.analyzer.model.UserAction;
import ru.practicum.analyzer.repository.EventSimilarityRepository;
import ru.practicum.analyzer.repository.UserActionRepository;
import ru.practicum.ewm.stats.avro.ActionTypeAvro;
import ru.practicum.ewm.stats.avro.EventSimilarityAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

@Service
@Slf4j
@RequiredArgsConstructor
public class RecommendationDataService {

    private final UserActionRepository userActionRepository;
    private final EventSimilarityRepository similarityRepository;

    @Transactional
    public void saveUserAction(UserActionAvro avro) {
        double newWeight = getWeight(avro.getActionType());

        UserAction entity = userActionRepository
                .findByUserIdAndEventId(avro.getUserId(), avro.getEventId())
                .orElseGet(() -> UserAction.builder()
                        .userId(avro.getUserId())
                        .eventId(avro.getEventId())
                        .weight(newWeight)
                        .timestamp(avro.getTimestamp())
                        .build());

        if (entity.getId() != null) {
            if (newWeight > entity.getWeight()) {
                entity.setWeight(newWeight);
            }
            if (avro.getTimestamp().isAfter(entity.getTimestamp())) {
                entity.setTimestamp(avro.getTimestamp());
            }
        }

        userActionRepository.save(entity);
    }

    @Transactional
    public void saveEventSimilarity(EventSimilarityAvro avro) {
        long first = Math.min(avro.getEventA(), avro.getEventB());
        long second = Math.max(avro.getEventA(), avro.getEventB());

        EventSimilarity entity = similarityRepository
                .findByEventAAndEventB(first, second)
                .orElseGet(() -> EventSimilarity.builder()
                        .eventA(first)
                        .eventB(second)
                        .score(avro.getScore())
                        .timestamp(avro.getTimestamp())
                        .build());

        entity.setScore(avro.getScore());
        entity.setTimestamp(avro.getTimestamp());
        similarityRepository.save(entity);
    }

    private double getWeight(ActionTypeAvro actionType) {
        return switch (actionType) {
            case VIEW -> 0.4;
            case REGISTER -> 0.8;
            case LIKE -> 1.0;
        };
    }
}