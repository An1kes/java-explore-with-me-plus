package ru.practicum.aggregator.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import ru.practicum.ewm.stats.avro.UserActionAvro;

@Service
@Slf4j
@RequiredArgsConstructor
public class UserActionConsumer {

    private final SimilarityService similarityService;

    @KafkaListener(topics = "${stats.kafka.topic.user-actions:stats.user-actions.v1}")
    public void consume(UserActionAvro action) {
        log.info("Aggregator получил действие: userId={}, eventId={}, type={}",
                action.getUserId(), action.getEventId(), action.getActionType());
        similarityService.processUserAction(action);
    }
}