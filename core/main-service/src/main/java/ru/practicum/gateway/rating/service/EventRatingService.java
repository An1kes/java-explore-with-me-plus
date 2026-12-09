package ru.practicum.gateway.rating.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ru.practicum.gateway.event.model.Event;
import ru.practicum.gateway.rating.client.RatingClient;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class EventRatingService {

    private final RatingClient ratingClient;

    public long getRating(Long eventId) {
        try {
            return ratingClient.getRating(eventId);
        } catch (Exception e) {
            log.warn("Rating-service недоступен, возвращаем дефолтный рейтинг 0: {}", e.getMessage());
            return 0L;
        }
    }

    public Map<Long, Long> getRatings(List<Event> events) {
        if (events == null || events.isEmpty()) {
            return Map.of();
        }
        List<Long> eventIds = events.stream().map(Event::getId).toList();
        try {
            return ratingClient.getRatings(eventIds);
        } catch (Exception e) {
            log.warn("Rating-service недоступен, возвращаем пустую карту рейтингов: {}", e.getMessage());
            return Map.of();
        }
    }
}