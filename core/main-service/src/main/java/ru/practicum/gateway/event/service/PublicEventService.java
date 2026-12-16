package ru.practicum.gateway.event.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.gateway.client.RequestClient;
import ru.practicum.gateway.event.dto.EventFullDto;
import ru.practicum.gateway.event.dto.EventShortDto;
import ru.practicum.gateway.event.mapper.EventMapper;
import ru.practicum.gateway.event.model.Event;
import ru.practicum.gateway.event.model.EventState;
import ru.practicum.gateway.event.repository.EventRepository;
import ru.practicum.gateway.exception.BadRequestException;
import ru.practicum.gateway.exception.NotFoundException;
import ru.practicum.gateway.request.dto.ParticipationRequestDto;
import ru.practicum.gateway.request.model.RequestStatus;
import ru.practicum.gateway.util.OffsetPageRequest;
import ru.practicum.stats.client.AnalyzerClient;
import ru.practicum.stats.client.CollectorClient;
import ru.practicum.stats.collector.ActionTypeProto;
import ru.practicum.stats.dashboard.RecommendedEventProto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class PublicEventService {
    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final EventRepository eventRepository;
    private final RequestClient requestClient;
    private final AnalyzerClient analyzerClient;
    private final CollectorClient collectorClient;

    public enum EventSort {
        EVENT_DATE,
        VIEWS,
        RATING
    }

    public List<EventShortDto> getEvents(
            String text,
            List<Long> categories,
            Boolean paid,
            String rangeStart,
            String rangeEnd,
            boolean onlyAvailable,
            String sort,
            int from,
            int size
    ) {
        validatePage(from, size);

        LocalDateTime start = parseDate(rangeStart, false);
        LocalDateTime end = parseDate(rangeEnd, true);

        if (start == null) {
            start = LocalDateTime.now();
        }
        if (end != null && start.isAfter(end)) {
            throw new BadRequestException("rangeStart must be before rangeEnd");
        }
        if (end == null) {
            end = LocalDateTime.of(9999, 12, 31, 23, 59, 59);
        }

        EventSort eventSort;
        try {
            eventSort = sort == null ? EventSort.EVENT_DATE : EventSort.valueOf(sort);
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("Unknown sort value: " + sort);
        }

        boolean textEmpty = text == null || text.isBlank();
        String normalizedText = textEmpty ? "" : text.toLowerCase(Locale.ROOT);
        boolean categoriesEmpty = categories == null || categories.isEmpty();
        List<Long> categoryIds = categoriesEmpty ? List.of(-1L) : categories;
        boolean paidEmpty = paid == null;
        boolean paidValue = Boolean.TRUE.equals(paid);

        Pageable pageable = eventSort == EventSort.EVENT_DATE
                ? new OffsetPageRequest(from, size, Sort.unsorted())
                : Pageable.unpaged();

        List<Event> events = eventRepository.findPublicEvents(
                EventState.PUBLISHED,
                normalizedText,
                textEmpty,
                categoryIds,
                categoriesEmpty,
                paidValue,
                paidEmpty,
                start,
                end,
                onlyAvailable,
                RequestStatus.CONFIRMED,
                pageable
        );

        Map<Long, Double> ratings = loadRatings(events);
        if (eventSort == EventSort.VIEWS || eventSort == EventSort.RATING) {
            events = events.stream()
                    .sorted(Comparator
                            .<Event>comparingDouble(event -> ratings.getOrDefault(event.getId(), 0.0))
                            .reversed()
                            .thenComparing(Event::getId))
                    .toList();
            events = page(events, from, size);
        }

        Map<Long, Long> confirmed = loadConfirmedRequests(events);
        return events.stream()
                .map(event -> toShortDto(
                        event,
                        confirmed.getOrDefault(event.getId(), 0L),
                        ratings.getOrDefault(event.getId(), 0.0)))
                .toList();
    }

    public EventFullDto getEvent(long eventId) {
        Event event = eventRepository.findByIdAndState(eventId, EventState.PUBLISHED)
                .orElseThrow(() -> new NotFoundException("Event id=" + eventId + " was not found"));

        double rating = loadRatings(List.of(event)).getOrDefault(eventId, 0.0);
        return toFullDto(event, confirmedRequests(eventId), rating);
    }

    public List<EventShortDto> getRecommendations(long userId, int maxResults) {
        List<RecommendedEventProto> recommendations = analyzerClient
                .getRecommendationsForUser(userId, maxResults)
                .toList();

        if (recommendations.isEmpty()) {
            return List.of();
        }

        List<Long> recommendedIds = recommendations.stream()
                .map(RecommendedEventProto::getEventId)
                .toList();

        Map<Long, Event> eventsById = eventRepository.findAllById(recommendedIds).stream()
                .collect(Collectors.toMap(Event::getId, Function.identity()));

        List<Event> orderedEvents = recommendedIds.stream()
                .map(eventsById::get)
                .filter(Objects::nonNull)
                .toList();

        Map<Long, Double> ratings = loadRatings(orderedEvents);
        Map<Long, Long> confirmed = loadConfirmedRequests(orderedEvents);

        return orderedEvents.stream()
                .map(event -> toShortDto(
                        event,
                        confirmed.getOrDefault(event.getId(), 0L),
                        ratings.getOrDefault(event.getId(), 0.0)))
                .toList();
    }

    public void likeEvent(long userId, long eventId) {
        eventRepository.findByIdAndState(eventId, EventState.PUBLISHED)
                .orElseThrow(() -> new NotFoundException("Event id=" + eventId + " was not found"));

        boolean visited;
        try {
            List<ParticipationRequestDto> participants = requestClient.getEventParticipants(eventId);
            visited = participants.stream()
                    .anyMatch(r -> Long.valueOf(userId).equals(r.getRequester())
                            && r.getStatus() == RequestStatus.CONFIRMED);
        } catch (Exception e) {
            log.warn("Не удалось проверить участие userId={} в eventId={}", userId, eventId, e);
            visited = false;
        }

        if (!visited) {
            throw new BadRequestException(
                    "Пользователь id=" + userId + " может лайкать только посещённые им мероприятия");
        }

        collectorClient.sendUserAction(userId, eventId, ActionTypeProto.ACTION_LIKE);
    }

    public List<EventShortDto> toShortDtos(List<Event> events) {
        Map<Long, Double> ratings = loadRatings(events);
        Map<Long, Long> confirmed = loadConfirmedRequests(events);
        return events.stream()
                .map(event -> toShortDto(
                        event,
                        confirmed.getOrDefault(event.getId(), 0L),
                        ratings.getOrDefault(event.getId(), 0.0)))
                .toList();
    }

    public Map<Long, Double> loadRatings(List<Event> events) {
        if (events == null || events.isEmpty()) {
            return Map.of();
        }
        List<Long> eventIds = events.stream().map(Event::getId).toList();
        try {
            return analyzerClient.getInteractionsCount(eventIds)
                    .collect(Collectors.toMap(
                            RecommendedEventProto::getEventId,
                            RecommendedEventProto::getScore,
                            Double::sum
                    ));
        } catch (Exception e) {
            log.warn("Analyzer is unavailable", e);
            return Map.of();
        }
    }

    private EventShortDto toShortDto(Event event, long confirmedRequests, double rating) {
        EventShortDto dto = EventMapper.toEventShortDto(event);
        dto.setConfirmedRequests(confirmedRequests);
        dto.setRating(rating);
        return dto;
    }

    private EventFullDto toFullDto(Event event, long confirmedRequests, double rating) {
        EventFullDto dto = EventMapper.toEventFullDto(event);
        dto.setConfirmedRequests(confirmedRequests);
        dto.setRating(rating);
        return dto;
    }

    private Map<Long, Long> loadConfirmedRequests(List<Event> events) {
        if (events == null || events.isEmpty()) {
            return Map.of();
        }
        List<Long> eventIds = events.stream().map(Event::getId).toList();
        try {
            return requestClient.getConfirmedRequestsCounts(eventIds);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private long confirmedRequests(long eventId) {
        try {
            return requestClient.getConfirmedRequestsCount(eventId);
        } catch (Exception e) {
            return 0L;
        }
    }

    private LocalDateTime parseDate(String value, boolean endOfDay) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(value, FORMATTER);
        } catch (DateTimeParseException exception) {
            try {
                LocalDate date = LocalDate.parse(value);
                return endOfDay ? date.atTime(LocalTime.MAX) : date.atStartOfDay();
            } catch (DateTimeParseException ignored) {
                throw new BadRequestException(
                        "Invalid date format: " + value +
                                ". Expected yyyy-MM-dd or yyyy-MM-dd HH:mm:ss"
                );
            }
        }
    }

    private void validatePage(int from, int size) {
        if (from < 0 || size < 1) {
            throw new BadRequestException("from must be >= 0 and size must be > 0");
        }
    }

    private <T> List<T> page(List<T> values, int from, int size) {
        if (from >= values.size()) {
            return List.of();
        }
        return values.subList(from, Math.min(from + size, values.size()));
    }
}