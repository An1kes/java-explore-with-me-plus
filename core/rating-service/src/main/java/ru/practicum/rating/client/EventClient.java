package ru.practicum.rating.client;

import lombok.Data;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "main-service")
public interface EventClient {
    @GetMapping("/internal/events/{eventId}")
    EventInternalDto getEventById(@PathVariable("eventId") Long eventId);

    @Data
    class EventInternalDto {
        private Long id;
        private Long initiatorId;
        private String state;
    }
}