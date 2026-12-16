package ru.practicum.rating.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import ru.practicum.rating.service.EventRatingService;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/internal/ratings")
@RequiredArgsConstructor
public class InternalRatingController {
    private final EventRatingService ratingService;

    @GetMapping("/{eventId}")
    public long getRating(@PathVariable Long eventId) {
        return ratingService.getRating(eventId);
    }

    @GetMapping
    public Map<Long, Long> getRatings(@RequestParam List<Long> eventIds) {
        return ratingService.getRatingsByIds(eventIds);
    }
}