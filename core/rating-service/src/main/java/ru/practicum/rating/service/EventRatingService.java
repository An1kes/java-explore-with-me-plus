package ru.practicum.rating.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.rating.client.EventClient;
import ru.practicum.rating.client.UserClient;
import ru.practicum.rating.dto.EventRatingSum;
import ru.practicum.rating.exception.NotFoundException;
import ru.practicum.rating.model.EventRating;
import ru.practicum.rating.repository.EventRatingRepository;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class EventRatingService {
    private static final short LIKE = 1;
    private static final short DISLIKE = -1;

    private final EventRatingRepository ratingRepository;
    private final UserClient userClient;
    private final EventClient eventClient;

    @Transactional
    public void toggleLike(Long userId, Long eventId) {
        toggle(userId, eventId, LIKE);
    }

    @Transactional
    public void toggleDislike(Long userId, Long eventId) {
        toggle(userId, eventId, DISLIKE);
    }

    public long getRating(Long eventId) {
        Long rating = ratingRepository.sumByEventId(eventId);
        return rating != null ? rating : 0L;
    }

    public Map<Long, Long> getRatingsByIds(List<Long> eventIds) {
        if (eventIds == null || eventIds.isEmpty()) {
            return Map.of();
        }
        return ratingRepository.sumByEventIds(eventIds).stream()
                .collect(Collectors.toMap(EventRatingSum::eventId, EventRatingSum::rating));
    }

    private void toggle(Long userId, Long eventId, short value) {
        boolean userExists = userClient.checkUserExists(userId);
        if (!userExists) {
            throw new NotFoundException("User with id " + userId + " not found");
        }

        try {
            eventClient.getEventById(eventId);
        } catch (Exception e) {
            throw new NotFoundException("Event with id " + eventId + " not found");
        }

        ratingRepository.findByEventIdAndUserId(eventId, userId)
                .ifPresentOrElse(current -> {
                    if (current.getRating() == value) {
                        ratingRepository.delete(current);
                        log.info("Rating deleted for userId={}, eventId={}", userId, eventId);
                    } else {
                        current.setRating(value);
                        ratingRepository.save(current);
                        log.info("Rating updated to {} for userId={}, eventId={}", value, userId, eventId);
                    }
                }, () -> {
                    ratingRepository.save(EventRating.builder()
                            .eventId(eventId)
                            .userId(userId)
                            .rating(value)
                            .build());
                    log.info("Rating {} created for userId={}, eventId={}", value, userId, eventId);
                });
    }
}