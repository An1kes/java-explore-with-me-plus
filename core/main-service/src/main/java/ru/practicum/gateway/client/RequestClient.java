package ru.practicum.gateway.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import ru.practicum.gateway.event.dto.EventRequestStatusUpdateRequest;
import ru.practicum.gateway.event.dto.EventRequestStatusUpdateResult;
import ru.practicum.gateway.request.dto.ParticipationRequestDto;

import java.util.List;
import java.util.Map;

@FeignClient(name = "request-service")
public interface RequestClient {

    @GetMapping("/internal/requests/confirmed-count")
    long getConfirmedRequestsCount(@RequestParam("eventId") Long eventId);

    @GetMapping("/internal/requests/confirmed-counts")
    Map<Long, Long> getConfirmedRequestsCounts(@RequestParam("eventIds") List<Long> eventIds);

    @GetMapping("/internal/requests/event/{eventId}/participants")
    List<ParticipationRequestDto> getEventParticipants(@PathVariable("eventId") Long eventId);

    @PatchMapping("/internal/requests/event/{eventId}/status")
    EventRequestStatusUpdateResult changeRequestStatus(
            @PathVariable("eventId") Long eventId,
            @RequestBody EventRequestStatusUpdateRequest request,
            @RequestParam("participantLimit") int participantLimit);
}