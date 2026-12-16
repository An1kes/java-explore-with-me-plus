package ru.practicum.request.client.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class EventDto {
    private Long id;
    private Long initiatorId;
    private String state;
    private int participantLimit;
    private boolean requestModeration;
}