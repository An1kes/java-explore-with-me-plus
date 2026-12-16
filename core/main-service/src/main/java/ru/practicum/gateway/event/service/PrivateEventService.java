package ru.practicum.gateway.event.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.gateway.category.model.Category;
import ru.practicum.gateway.category.repository.CategoryRepository;
import ru.practicum.gateway.event.dto.*;
import ru.practicum.gateway.event.mapper.EventMapper;
import ru.practicum.gateway.event.model.Event;
import ru.practicum.gateway.event.model.EventState;
import ru.practicum.gateway.event.repository.EventRepository;
import ru.practicum.gateway.exception.BadRequestException;
import ru.practicum.gateway.exception.ConflictException;
import ru.practicum.gateway.exception.NotFoundException;
import ru.practicum.gateway.request.dto.ParticipationRequestDto;
import ru.practicum.gateway.user.model.User;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PrivateEventService {

    private final EventRepository eventRepository;
    private final ru.practicum.gateway.client.UserClient userClient;
    private final ru.practicum.gateway.client.RequestClient requestClient;
    private final CategoryRepository categoryRepository;
    private final PublicEventService publicEventService;

    /**
     * Получение событий, добавленных текущим пользователем
     */
    public List<EventShortDto> getEvents(Long userId, int from, int size) {
        log.info("Getting events for user with id: {}", userId);

        checkUserExists(userId);

        Pageable pageable = PageRequest.of(from / size, size);
        List<Event> events = eventRepository.findAllByInitiatorId(userId, pageable);
        Map<Long, Long> confirmedRequests = getConfirmedRequests(events);
        Map<Long, Double> ratings = publicEventService.loadRatings(events);

        return events.stream()
                .map(event -> {
                    EventShortDto dto = EventMapper.toEventShortDto(event);
                    dto.setConfirmedRequests(confirmedRequests.getOrDefault(event.getId(), 0L));
                    dto.setRating(ratings.getOrDefault(event.getId(), 0.0));
                    return dto;
                })
                .collect(Collectors.toList());
    }

    /**
     * Добавление нового события
     */
    @Transactional
    public EventFullDto createEvent(Long userId, NewEventDto newEventDto) {
        log.info("Creating new event for user: {}", userId);

        User initiator = checkUserExists(userId);
        Category category = checkCategoryExists(newEventDto.getCategory());


        if (newEventDto.getEventDate().isBefore(LocalDateTime.now().plusHours(2))) {
            throw new BadRequestException("Event date must be at least 2 hours from now");
        }

        Event event = EventMapper.toEntity(newEventDto, category, initiator);
        Event saved = eventRepository.save(event);

        log.info("Event created with id: {}", saved.getId());
        return EventMapper.toEventFullDto(saved);
    }

    /**
     * Получение полной информации о событии по его id
     */
    public EventFullDto getEventById(Long userId, Long eventId) {
        log.info("Getting event {} for user {}", eventId, userId);

        checkUserExists(userId);

        Event event = eventRepository.findByIdAndInitiatorId(eventId, userId)
                .orElseThrow(() -> new NotFoundException("Event with id " + eventId + " not found"));

        long confirmedRequests = requestClient.getConfirmedRequestsCount(eventId);
        EventFullDto dto = EventMapper.toEventFullDto(event);
        dto.setConfirmedRequests(confirmedRequests);
        dto.setRating(publicEventService.loadRatings(List.of(event)).getOrDefault(eventId, 0.0));

        return dto;
    }

    /**
     * Изменение события добавленного текущим пользователем
     */
    @Transactional
    public EventFullDto updateEvent(Long userId, Long eventId, UpdateEventUserRequest updateRequest) {
        log.info("Updating event {} for user {}", eventId, userId);

        checkUserExists(userId);

        Event event = eventRepository.findByIdAndInitiatorId(eventId, userId)
                .orElseThrow(() -> new NotFoundException("Event with id " + eventId + " not found"));


        if (event.getState() != EventState.PENDING && event.getState() != EventState.CANCELED) {
            throw new ConflictException("Only pending or canceled events can be changed");
        }


        if (updateRequest.getStateAction() != null) {
            switch (updateRequest.getStateAction()) {
                case "SEND_TO_REVIEW":
                    event.setState(EventState.PENDING);
                    break;
                case "CANCEL_REVIEW":
                    event.setState(EventState.CANCELED);
                    break;
                default:
                    throw new BadRequestException("Unknown state action: " + updateRequest.getStateAction());
            }
        }


        Category category = null;
        if (updateRequest.getCategory() != null) {
            category = categoryRepository.findById(updateRequest.getCategory())
                    .orElseThrow(() -> new NotFoundException("Category with id " + updateRequest.getCategory() + " not found"));
        }


        EventMapper.updateEventFromRequest(event, updateRequest, category);


        if (event.getEventDate().isBefore(LocalDateTime.now().plusHours(2))) {
            throw new BadRequestException("Event date must be at least 2 hours from now");
        }

        Event updated = eventRepository.save(event);
        log.info("Event {} updated", eventId);

        long confirmedRequests = requestClient.getConfirmedRequestsCount(eventId);
        EventFullDto dto = EventMapper.toEventFullDto(updated);
        dto.setConfirmedRequests(confirmedRequests);
        dto.setRating(publicEventService.loadRatings(List.of(event)).getOrDefault(eventId, 0.0));

        return dto;
    }

    /**
     * Получение информации о запросах на участие в событии
     */
    public List<ParticipationRequestDto> getEventParticipants(Long userId, Long eventId) {
        checkUserExists(userId);
        eventRepository.findByIdAndInitiatorId(eventId, userId)
                .orElseThrow(() -> new NotFoundException("Event with id " + eventId + " not found"));

        return requestClient.getEventParticipants(eventId);
    }

    /**
     * Изменение статуса (подтверждена, отменена) заявок на участие в событии
     */
    @Transactional
    public EventRequestStatusUpdateResult changeRequestStatus(
            Long userId, Long eventId, EventRequestStatusUpdateRequest request) {
        checkUserExists(userId);
        Event event = eventRepository.findByIdAndInitiatorId(eventId, userId)
                .orElseThrow(() -> new NotFoundException("Event with id " + eventId + " not found"));

        if (!event.getRequestModeration()) {
            throw new BadRequestException("Request moderation is disabled for this event");
        }

        return requestClient.changeRequestStatus(eventId, request, event.getParticipantLimit());
    }

    private User checkUserExists(Long userId) {
        if (!userClient.checkUserExists(userId)) {
            throw new NotFoundException("User with id " + userId + " not found");
        }
        return User.builder().id(userId).build();
    }

    private Category checkCategoryExists(Long categoryId) {
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new NotFoundException("Category with id " + categoryId + " not found"));
    }

    private Map<Long, Long> getConfirmedRequests(List<Event> events) {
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
}
