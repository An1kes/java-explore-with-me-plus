package ru.practicum.request.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.request.client.MainServiceClient;
import ru.practicum.request.client.dto.EventDto;
import ru.practicum.request.dto.EventRequestStatusUpdateRequest;
import ru.practicum.request.dto.EventRequestStatusUpdateResult;
import ru.practicum.request.dto.EventRequestsCount;
import ru.practicum.request.dto.ParticipationRequestDto;
import ru.practicum.request.exception.BadRequestException;
import ru.practicum.request.exception.ConflictException;
import ru.practicum.request.exception.NotFoundException;
import ru.practicum.request.mapper.RequestMapper;
import ru.practicum.request.model.ParticipationRequest;
import ru.practicum.request.model.RequestStatus;
import ru.practicum.request.repository.ParticipationRequestRepository;
import ru.practicum.stats.client.CollectorClient;
import ru.practicum.stats.collector.ActionTypeProto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RequestService {

    private final ParticipationRequestRepository requestRepository;
    private final MainServiceClient mainServiceClient;
    private final CollectorClient collectorClient;

    public List<ParticipationRequestDto> getUserRequests(Long userId) {
        log.info("Getting requests for user with id: {}", userId);
        validateUserExists(userId);

        return requestRepository.findAllByRequesterId(userId).stream()
                .map(RequestMapper::toDto)
                .collect(Collectors.toList());
    }

    @Transactional
    public ParticipationRequestDto addParticipationRequest(Long userId, Long eventId) {
        log.info("Adding participation request: userId={}, eventId={}", userId, eventId);

        validateUserExists(userId);
        EventDto event = mainServiceClient.getEventById(eventId);

        if (!"PUBLISHED".equalsIgnoreCase(event.getState())) {
            throw new ConflictException("Cannot participate in unpublished event");
        }

        if (event.getInitiatorId().equals(userId)) {
            throw new ConflictException("Event initiator cannot participate in own event");
        }

        if (requestRepository.existsByEventIdAndRequesterIdAndStatus(eventId, userId, RequestStatus.PENDING)
                || requestRepository.existsByEventIdAndRequesterIdAndStatus(eventId, userId, RequestStatus.CONFIRMED)) {
            throw new ConflictException("Duplicate request already exists");
        }

        long confirmedCount = requestRepository.countByEventIdAndStatus(eventId, RequestStatus.CONFIRMED);
        if (event.getParticipantLimit() != 0 && confirmedCount >= event.getParticipantLimit()) {
            throw new ConflictException("Participant limit has been reached");
        }

        ParticipationRequest request = ParticipationRequest.builder()
                .eventId(eventId)
                .requesterId(userId)
                .created(LocalDateTime.now())
                .status(RequestStatus.PENDING)
                .build();

        if (!event.isRequestModeration() || event.getParticipantLimit() == 0) {
            request.setStatus(RequestStatus.CONFIRMED);
        }

        ParticipationRequest saved = requestRepository.save(request);
        collectorClient.sendUserAction(userId, eventId, ActionTypeProto.ACTION_REGISTER);

        log.info("Participation request created with id: {}", saved.getId());
        return RequestMapper.toDto(saved);
    }

    @Transactional
    public ParticipationRequestDto cancelRequest(Long userId, Long requestId) {
        log.info("Canceling request: userId={}, requestId={}", userId, requestId);
        validateUserExists(userId);

        ParticipationRequest request = requestRepository.findByIdAndRequesterId(requestId, userId)
                .orElseThrow(() -> new NotFoundException("Request with id " + requestId + " not found"));

        if (request.getStatus() == RequestStatus.REJECTED || request.getStatus() == RequestStatus.CANCELED) {
            throw new BadRequestException("Request cannot be canceled because it is already " + request.getStatus());
        }

        request.setStatus(RequestStatus.CANCELED);
        ParticipationRequest canceled = requestRepository.save(request);
        log.info("Request {} canceled", requestId);
        return RequestMapper.toDto(canceled);
    }

    public Map<Long, Long> getConfirmedRequestsCounts(List<Long> eventIds) {
        if (eventIds == null || eventIds.isEmpty()) {
            return Map.of();
        }
        return requestRepository.countByEventIdsAndStatus(eventIds, RequestStatus.CONFIRMED).stream()
                .collect(Collectors.toMap(
                        EventRequestsCount::getEventId,
                        EventRequestsCount::getConfirmedRequests
                ));
    }

    public long getConfirmedRequestsCount(Long eventId) {
        return requestRepository.countByEventIdAndStatus(eventId, RequestStatus.CONFIRMED);
    }

    private void validateUserExists(Long userId) {
        boolean exists = mainServiceClient.checkUserExists(userId);
        if (!exists) {
            throw new NotFoundException("User with id " + userId + " not found");
        }
    }

    public List<ParticipationRequestDto> getEventParticipants(Long eventId) {
        return requestRepository.findAllByEventId(eventId).stream()
                .map(RequestMapper::toDto)
                .collect(Collectors.toList());
    }

    @Transactional
    public EventRequestStatusUpdateResult changeRequestStatus(
            Long eventId, EventRequestStatusUpdateRequest updateRequest, int participantLimit) {

        long confirmedCount = requestRepository.countByEventIdAndStatus(eventId, RequestStatus.CONFIRMED);
        if (participantLimit != 0 && confirmedCount >= participantLimit) {
            throw new ConflictException("Participant limit has been reached");
        }

        List<ParticipationRequest> requests = requestRepository.findAllById(updateRequest.getRequestIds());
        List<ParticipationRequestDto> confirmed = new ArrayList<>();
        List<ParticipationRequestDto> rejected = new ArrayList<>();

        for (ParticipationRequest req : requests) {
            if (req.getStatus() != RequestStatus.PENDING) {
                throw new ConflictException("Request must have status PENDING");
            }

            if ("CONFIRMED".equalsIgnoreCase(updateRequest.getStatus())) {
                if (participantLimit != 0 && confirmedCount >= participantLimit) {
                    req.setStatus(RequestStatus.REJECTED);
                    rejected.add(RequestMapper.toDto(req));
                } else {
                    req.setStatus(RequestStatus.CONFIRMED);
                    confirmed.add(RequestMapper.toDto(req));
                    confirmedCount++;
                }
            } else if ("REJECTED".equalsIgnoreCase(updateRequest.getStatus())) {
                req.setStatus(RequestStatus.REJECTED);
                rejected.add(RequestMapper.toDto(req));
            } else {
                throw new BadRequestException("Unknown status: " + updateRequest.getStatus());
            }
        }

        requestRepository.saveAll(requests);
        return new EventRequestStatusUpdateResult(confirmed, rejected);
    }
}