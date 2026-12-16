package ru.practicum.gateway.rating.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

@FeignClient(name = "rating-service")
public interface RatingClient {

    @GetMapping("/internal/ratings/{eventId}")
    long getRating(@PathVariable("eventId") Long eventId);

    @GetMapping("/internal/ratings")
    Map<Long, Long> getRatings(@RequestParam("eventIds") List<Long> eventIds);
}