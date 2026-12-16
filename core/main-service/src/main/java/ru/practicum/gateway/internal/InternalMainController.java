package ru.practicum.gateway.internal;

import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import ru.practicum.gateway.event.model.Event;
import ru.practicum.gateway.event.repository.EventRepository;
import ru.practicum.gateway.exception.NotFoundException;
import ru.practicum.gateway.user.repository.UserRepository;

@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class InternalMainController {

    private final UserRepository userRepository;
    private final EventRepository eventRepository;

    @GetMapping("/users/{userId}/exists")
    public boolean checkUserExists(@PathVariable Long userId) {
        return userRepository.existsById(userId);
    }

    @GetMapping("/events/{eventId}")
    public EventDto getEvent(@PathVariable Long eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new NotFoundException("Event with id " + eventId + " not found"));

        return EventDto.builder()
                .id(event.getId())
                .initiatorId(event.getInitiator().getId())
                .state(event.getState().name())
                .participantLimit(event.getParticipantLimit())
                .requestModeration(event.getRequestModeration())
                .build();
    }

    @Data
    @Builder
    public static class EventDto {
        private Long id;
        private Long initiatorId;
        private String state;
        private int participantLimit;
        private boolean requestModeration;
    }
}