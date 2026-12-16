package ru.practicum.request.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import ru.practicum.request.service.RequestService;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/internal/requests")
@RequiredArgsConstructor
public class InternalRequestController {
    private final RequestService requestService;

    @GetMapping("/confirmed-counts")
    public Map<Long, Long> getConfirmedRequestsCounts(@RequestParam List<Long> eventIds) {
        return requestService.getConfirmedRequestsCounts(eventIds);
    }

    @GetMapping("/confirmed-count")
    public long getConfirmedRequestsCount(@RequestParam Long eventId) {
        return requestService.getConfirmedRequestsCount(eventId);
    }

    @GetMapping("/event/{eventId}/participants")
    public List<ru.practicum.request.dto.ParticipationRequestDto> getEventParticipants(@PathVariable Long eventId) {
        return requestService.getEventParticipants(eventId);
    }

    @PatchMapping("/event/{eventId}/status")
    public ru.practicum.request.dto.EventRequestStatusUpdateResult changeRequestStatus(
            @PathVariable Long eventId,
            @RequestBody ru.practicum.request.dto.EventRequestStatusUpdateRequest request,
            @RequestParam(defaultValue = "0") int participantLimit) {
        return requestService.changeRequestStatus(eventId, request, participantLimit);
    }
}