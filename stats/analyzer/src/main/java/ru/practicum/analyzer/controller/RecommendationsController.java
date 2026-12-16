package ru.practicum.analyzer.controller;

import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.service.GrpcService;
import ru.practicum.analyzer.service.RecommendationService;
import ru.practicum.stats.dashboard.InteractionsCountRequestProto;
import ru.practicum.stats.dashboard.RecommendationsControllerGrpc;
import ru.practicum.stats.dashboard.RecommendedEventProto;
import ru.practicum.stats.dashboard.SimilarEventsRequestProto;
import ru.practicum.stats.dashboard.UserPredictionsRequestProto;

@GrpcService
@Slf4j
@RequiredArgsConstructor
public class RecommendationsController extends RecommendationsControllerGrpc.RecommendationsControllerImplBase {

    private final RecommendationService recommendationService;

    @Override
    public void getRecommendationsForUser(UserPredictionsRequestProto request,
                                          StreamObserver<RecommendedEventProto> responseObserver) {
        try {
            log.info("Analyzer getRecommendationsForUser: userId={}, maxResults={}",
                    request.getUserId(), request.getMaxResults());
            for (RecommendedEventProto event : recommendationService.getRecommendationsForUser(request)) {
                responseObserver.onNext(event);
            }
            responseObserver.onCompleted();
        } catch (Exception e) {
            log.error("Ошибка в getRecommendationsForUser", e);
            responseObserver.onError(Status.INTERNAL.withDescription(e.getLocalizedMessage()).withCause(e).asRuntimeException());
        }
    }

    @Override
    public void getSimilarEvents(SimilarEventsRequestProto request,
                                 StreamObserver<RecommendedEventProto> responseObserver) {
        try {
            log.info("Analyzer getSimilarEvents: eventId={}, userId={}, maxResults={}",
                    request.getEventId(), request.getUserId(), request.getMaxResults());
            for (RecommendedEventProto event : recommendationService.getSimilarEvents(request)) {
                responseObserver.onNext(event);
            }
            responseObserver.onCompleted();
        } catch (Exception e) {
            log.error("Ошибка в getSimilarEvents", e);
            responseObserver.onError(Status.INTERNAL.withDescription(e.getLocalizedMessage()).withCause(e).asRuntimeException());
        }
    }

    @Override
    public void getInteractionsCount(InteractionsCountRequestProto request,
                                     StreamObserver<RecommendedEventProto> responseObserver) {
        try {
            log.info("Analyzer getInteractionsCount: eventIds={}", request.getEventIdList());
            for (RecommendedEventProto event : recommendationService.getInteractionsCount(request)) {
                responseObserver.onNext(event);
            }
            responseObserver.onCompleted();
        } catch (Exception e) {
            log.error("Ошибка в getInteractionsCount", e);
            responseObserver.onError(Status.INTERNAL.withDescription(e.getLocalizedMessage()).withCause(e).asRuntimeException());
        }
    }
}