package ru.practicum.request.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import ru.practicum.request.client.dto.EventDto;

@FeignClient(name = "main-service")
public interface MainServiceClient {

    @GetMapping("/internal/users/{userId}/exists")
    boolean checkUserExists(@PathVariable("userId") Long userId);

    @GetMapping("/internal/events/{eventId}")
    EventDto getEventById(@PathVariable("eventId") Long eventId);
}